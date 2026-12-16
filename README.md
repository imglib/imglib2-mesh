[![Build Status](https://github.com/imglib/imglib2-mesh/actions/workflows/build.yml/badge.svg)](https://github.com/imglib/imglib2-mesh/actions/workflows/build.yml)

<div align="center">
  <img src="doc/Stanford-bunny-slicing.png" alt="The Stanford bunny sliced by 20 parallel planes, rendered as wireframe, shaded surface, and colored cross-sections." width="640">
</div>

# ImgLib2 Mesh

A Java library to manipulate triangle meshes along ImgLib2 data structures. 

Take surfaces out of images, cut them open, measure them, clean them up, write them to files, and rasterize them back. This library has only the data structure; there is no scene graph, no renderer.

The library targets Java 8, depends only on ImgLib2 core and a few small utilities (trove, commons-math3).

## Image to mesh

```java
// Surface of a binary image, by marching cubes.
Mesh raw = Meshes.marchingCubes( sphereMask );

// Marching cubes emits duplicated vertices at cube boundaries.
// Merge them (precision in decimal digits), then recompute normals.
BufferMesh deduped = Meshes.removeDuplicateVertices( raw, 2 );
BufferMesh mesh = new BufferMesh( deduped.vertices().size(), deduped.triangles().size() );
Meshes.calculateNormals( deduped, mesh );

// Shape descriptors, area-weighted and exact.
double volume      = MeshStats.volume( mesh );
double area        = MeshStats.surfaceArea( mesh );
double sphericity  = MeshStats.sphericity( mesh ); // 1 for a perfect sphere
double solidity    = MeshStats.solidity( mesh );
```

## Slicing

Cut a two-manifold mesh with any number of parallel planes and get back closed contours, classified as outer borders or hole borders, with their face interpolated normals.

```java
// Horizontal cuts at three Z positions.
List< Slice > slices = ZSlicer.slices( mesh, new double[] { 12., 16., 20. }, 1.0 );

// One tilted plane: normal (1,1,1), signed distance 27.
List< Section > tilted = MeshSlicer.slices( mesh, new double[] { 1., 1., 1. }, 1.0, 27.0 );

Contour3D contour = tilted.get( 0 ).iterator().next();
contour.area();               // signed area, > 0 for outer contours
contour.isInterior();         // outer border or hole border
contour.x( 0 );               // world coordinates, on the fly
```

If the mesh is not two-manifold, the slicer throws rather than silently returning broken contours.

The pipeline itself is the classical one, shared with CGAL's `Polygon_mesh_slicer`, VTK's cutters and the slicers of 3D-printing programs: cull the triangles that cross the plane, cut one segment per triangle, chain the segments into loops, classify the contours. 

What sets it apart is the robustness strategy: instead of exact arithmetic predicates, vertices snap to an even grid and planes to the odd midpoints between. This is the trick of integer-grid polygon clippers and of the slice-at-z-plus-epsilon of Slic3r and Cura. No vertex ever lies on a plane, so the crossing test per triangle is pure integer arithmetic. The cost is at most a few 10<sup>-4</sup> voxels of positional error, negligible next to the marching cubes error that produced the mesh.

And it is fast for a Java-native programme. Slicing 21 planes through marching-cubes spheres, single core on a laptop (2026, JDK 11):

| sphere | triangles | 21 planes |
|---|---|---|
| 64³ | 11 660 | 3 ms |
| 256³ | 207 564 | 7 ms |
| 1288³ | 8 335 196 | 58 ms |

(Best of five runs; the benchmark that produced these numbers is [`ZSlicerBenchmark`](src/test/java/net/imglib2/mesh/alg/zslicer/ZSlicerBenchmark.java).)

## Iterate inside a mesh

A closed mesh is also a region: `MeshIterable` walks exactly the voxels of any `RandomAccessible` that fall inside the mesh, using an image calibration to map between pixel and mesh coordinates. It is an `IterableInterval`, so it plugs into the usual ImgLib2 machinery: `forEach`, views, converters, whatever consumes an iterable interval.

```java
// Every voxel inside the mesh. The random accessible must cover the mesh
// bounding box; extend it with Views.extendBorder if needed. The calibration
// array holds the pixel sizes (1 here: pixel units = mesh units).
final MeshIterable< UnsignedByteType > inside = new MeshIterable<>(
        img.randomAccess(), mesh, new double[] { 1., 1., 1. } );

for ( final UnsignedByteType voxel : inside )
    total += voxel.getInteger();
```

`MeshCursor` gives the same iteration with access to the voxel coordinates (`getDoublePosition`), and `localizingCursor()` works as anywhere in ImgLib2.

## What is in it

| | |
|---|---|
| **Data structures** | [`Mesh`](src/main/java/net/imglib2/mesh/Mesh.java): vertices (position, normal, texture) and triangles, with parallel `float`/`double` accessors; [`BufferMesh`](src/main/java/net/imglib2/mesh/impl/nio/BufferMesh.java) (nio buffers, renderer-friendly), [`NaiveFloatMesh`](src/main/java/net/imglib2/mesh/impl/naive/NaiveFloatMesh.java) / [`NaiveDoubleMesh`](src/main/java/net/imglib2/mesh/impl/naive/NaiveDoubleMesh.java), views ([`TranslateMesh`](src/main/java/net/imglib2/mesh/view/TranslateMesh.java), [`TransformedMesh`](src/main/java/net/imglib2/mesh/view/TransformedMesh.java), [`ReadOnlyMesh`](src/main/java/net/imglib2/mesh/view/ReadOnlyMesh.java)). |
| **Image ⇄ mesh** | [Marching cubes](src/main/java/net/imglib2/mesh/alg/MarchingCubesBooleanType.java) for binary and [real-valued](src/main/java/net/imglib2/mesh/alg/MarchingCubesRealType.java) images; [`EuclideanDistanceVoxelization`](src/main/java/net/imglib2/mesh/alg/EuclideanDistanceVoxelization.java) to rasterize back. |
| **Slicing** | [`ZSlicer`](src/main/java/net/imglib2/mesh/alg/zslicer/ZSlicer.java) for Z planes, [`MeshSlicer`](src/main/java/net/imglib2/mesh/alg/zslicer/MeshSlicer.java) for any orientation; contours with area, classification, and normals. |
| **Measuring** | [`MeshStats`](src/main/java/net/imglib2/mesh/MeshStats.java): volume, surface area, solidity, sphericity, elongation, …; [`InertiaTensor`](src/main/java/net/imglib2/mesh/alg/InertiaTensor.java), [`EllipsoidFitter`](src/main/java/net/imglib2/mesh/alg/EllipsoidFitter.java), [convex hull](src/main/java/net/imglib2/mesh/alg/hull/ConvexHull.java) (quickhull), centroid, bounding box. |
| **Queries** | Point-in-mesh ([`Interior`](src/main/java/net/imglib2/mesh/alg/Interior.java)), ray–triangle intersection ([`MollerTrumbore`](src/main/java/net/imglib2/mesh/alg/MollerTrumbore.java)), [connected components](src/main/java/net/imglib2/mesh/alg/MeshConnectedComponents.java); a mesh as an iterable region over any image ([`MeshCursor`](src/main/java/net/imglib2/mesh/alg/MeshCursor.java), [`MeshIterable`](src/main/java/net/imglib2/mesh/alg/MeshIterable.java)). |
| **Cleanup** | Vertex dedup, [`SimplifyMesh`](src/main/java/net/imglib2/mesh/alg/SimplifyMesh.java) (fast mesh simplification), [`TaubinSmoothing`](src/main/java/net/imglib2/mesh/alg/TaubinSmoothing.java), normal calculation. |
| **I/O** | [PLY](src/main/java/net/imglib2/mesh/io/ply/PLYMeshIO.java) (ASCII and binary), [binary STL](src/main/java/net/imglib2/mesh/io/stl/STLMeshIO.java), [XYZ point clouds](src/main/java/net/imglib2/mesh/io/xyz/XYZPointsIO.java). |

## What is not in it yet

This library is intended to be small. Here are some things are missing and would like to have.

- **Adjacency.** Our `Mesh` is an index list; asking which triangles share an edge means scanning them. A half-edge or similar structure would make connected components, curvature, and repair much cheaper. 
- **Other mesh formats.** No [OBJ](https://en.wikipedia.org/wiki/Wavefront_.obj_file), no [OFF](https://en.wikipedia.org/wiki/OFF_%28file_format%29). PLY and STL cover our image-analysis needs, but that's it. STL is binary only.
- **Surface reconstruction from points.** The library reads XYZ point clouds but cannot build a surface out of them. We miss [Poisson reconstruction](https://en.wikipedia.org/wiki/Poisson_surface_reconstruction), ball pivoting, alpha shapes. Marching cubes only helps when the surface already lives in an image, which scans of real objects are not.
- **Mesh repair.** The slicer demands a two-manifold mesh and throws on anything less, but the library offers no tools to fix one: hole filling, duplicate-edge welding, consistent outward orientation. 
- **Curvature and distance queries.** Mean and Gaussian curvature, closest point on a mesh, point-to-mesh distance.
- **Booleans and remeshing.** Intersection, union, difference; isotropic remeshing; subdivision. 

Things that are deliberately absent rather than missing: rendering and scene management (use a graphics library), animation, and anything with GPU memory ownership. This is a geometry toolbox, not a graphics stack.

## Installation

ImgLib2 Mesh is released to the [SciJava Maven repository](https://maven.scijava.org/).
Add the repository and dependency to your `pom.xml`:

```xml
<repositories>
	<repository>
		<id>scijava.public</id>
		<url>https://maven.scijava.org/content/groups/public</url>
	</repository>
</repositories>

<dependencies>
	<dependency>
		<groupId>net.imglib2</groupId>
		<artifactId>imglib2-mesh</artifactId>
		<version>1.2.0</version>
	</dependency>
</dependencies>
```

If your project extends [pom-scijava](https://github.com/scijava/pom-scijava), the version is managed for you and can be omitted.

## Try the demo

The slicing demo above ships as a test source. From a checkout:

```sh
mvn test-compile exec:java \
    -Dexec.mainClass=net.imglib2.mesh.demo.BunnySlicingDemo \
    -Dexec.classpathScope=test
```

## Usage

[`ExamplesTest.java`](src/test/java/net/imglib2/mesh/ExamplesTest.java) is the living documentation.

## Building from source

Building requires JDK 11.0.17 or newer and Maven; the resulting library
targets Java 8.

```sh
git clone https://github.com/imglib/imglib2-mesh
cd imglib2-mesh
mvn clean install
```

## Contributing

Bug reports and pull requests are welcome on [GitHub](https://github.com/imglib/imglib2-mesh/issues). For questions and discussion, visit the [Image.sc Forum](https://forum.image.sc/tag/imagej).

## License

ImgLib2 Mesh is distributed under the [Simplified BSD License](LICENSE.txt).
