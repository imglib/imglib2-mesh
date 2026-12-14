/*-
 * #%L
 * 3D mesh structures for ImgLib2-related projects.
 * %%
 * Copyright (C) 2016 - 2026 ImgLib2 developers.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.mesh.alg.zslicer;

import static net.imglib2.mesh.util.MeshUtil.maxZ;
import static net.imglib2.mesh.util.MeshUtil.minZ;
import static net.imglib2.mesh.util.MeshUtil.mround;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

import gnu.trove.list.array.TDoubleArrayList;
import gnu.trove.list.array.TIntArrayList;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Triangles;
import net.imglib2.mesh.Vertices;
import net.imglib2.mesh.util.MeshUtil;
import net.imglib2.mesh.util.SortArray;

/**
 * Slice a mesh by a Z plane. Only works for meshes that are two-manifold
 * (otherwise contours are not closed): an {@link IllegalStateException} is
 * thrown if a contour fails to close.
 * <p>
 * Round the Z coordinates of vertices and the plane position to even and odd
 * multiples of a small fraction of the mesh size, so that they don't intersect.
 * Build contours
 * by iterating from an intersecting edge to the adjacent one, with a determined
 * orientation (CCW for interior contours). The contours returned "know" whether
 * they limit the interior or exterior of the mesh.
 * <p>
 * Inspired from
 * https://github.com/rminetto/slicing/blob/main/code-python/slicer.py#L377
 * <p>
 * Limits: vertex and triangle indices are handled as 32-bit integers (all
 * mesh implementations store indices as <code>int</code>), so meshes with
 * more than 2<sup>31</sup> vertices or triangles are not supported. Mesh
 * utility methods such as {@link MeshUtil#edgeID(int, int)} pack indices
 * into a <code>long</code>, capping the vertex count at 2<sup>32</sup>.
 *
 * @author Jean-Yves Tinevez
 *
 */
public class ZSlicer
{

	static final double EPS = 4e-4;

	public static List< Slice > slices( final Mesh mesh, final double[] zs, final double zScale )
	{

		/*
		 * Slice plane Z positions to odd multiples of eps.
		 */
		final double eps = EPS * zScale;
		final double[] zrs = new double[ zs.length ];
		for ( int i = 0; i < zs.length; i++ )
			zrs[ i ] = mround( zs[ i ], eps, 2, 1 );

		/*
		 * A triangle crosses the plane at zr when its (rounded) minZ is below
		 * zr and its maxZ above zr. We collect the crossing triangles of all
		 * planes with a sweep: planes are processed in ascending order,
		 * triangles join the active set when the sweep passes their minZ and
		 * leave it when it passes their maxZ. The active set is a heap
		 * ordered by maxZ, so the total cost is O( N log N ), plus O( k ) per
		 * plane to iterate the k triangles that actually cross it.
		 */

		// Collect minZ & maxZ of vertices.
		final Triangles triangles = mesh.triangles();
		final Vertices vertices = mesh.vertices();
		final int nT = triangles.size();

		final double[] minZs = new double[ nT ];
		final double[] maxZs = new double[ nT ];
		for ( int t = 0; t < nT; t++ )
		{
			final long v0 = triangles.vertex0( t );
			final long v1 = triangles.vertex1( t );
			final long v2 = triangles.vertex2( t );
			minZs[ t ] = minZ( vertices, v0, v1, v2, eps );
			maxZs[ t ] = maxZ( vertices, v0, v1, v2, eps );
		}
		/*
		 * Sort triangles by minZ. The rounded minZ sits exactly on the eps
		 * grid, so the pair ( grid index, triangle id ) packs into one long and
		 * sorts with the primitive Arrays.sort. This brings an order of
		 * magnitude faster than an indirect quicksort. Grid indices beyond 32
		 * bits fall back to the indirect quicksort.
		 */
		final long[] keys = new long[ nT ];
		boolean wideRange = false;
		for ( int t = 0; t < nT; t++ )
		{
			final long y = Math.round( minZs[ t ] / ( 2 * eps ) );
			if ( y > Integer.MAX_VALUE || y < Integer.MIN_VALUE )
			{
				wideRange = true;
				break;
			}
			keys[ t ] = ( y << 32 ) | ( t & 0xffffffffL );
		}
		final int[] byMinZ = new int[ nT ];
		if ( wideRange )
		{
			System.arraycopy( SortArray.quicksort( minZs ), 0, byMinZ, 0, nT );
		}
		else
		{
			Arrays.sort( keys );
			for ( int t = 0; t < nT; t++ )
			{
				byMinZ[ t ] = ( int ) keys[ t ];
				minZs[ t ] = ( keys[ t ] >> 32 ) * 2 * eps;
			}
		}

		// Active set: triangle ids in a heap ordered by maxZ.
		final PriorityQueue< Integer > active = new PriorityQueue<>( Math.max( 1, nT ),
				( a, b ) -> Double.compare( maxZs[ a ], maxZs[ b ] ) );

		/*
		 * Planes must be processed in ascending order; the caller's order is
		 * preserved in the output.
		 */
		final int[] order = SortArray.quicksort( zrs.clone() );
		final int[] crossing = new int[ nT ];
		final List< Slice > slices = new ArrayList<>( zrs.length );
		for ( int i = 0; i < zrs.length; i++ )
			slices.add( null );

		int next = 0;
		for ( final int i : order )
		{
			final double zr = zrs[ i ];
			/*
			 * NB: minZs is sorted in place by the quicksort above, so minZs[
			 * next ] is the next smallest minZ, owned by byMinZ[ next ].
			 */
			while ( next < nT && minZs[ next ] < zr )
				active.add( byMinZ[ next++ ] );
			while ( !active.isEmpty() && maxZs[ active.peek() ] <= zr )
				active.poll();

			int k = 0;
			for ( final Integer t : active )
				crossing[ k++ ] = t;
			slices.set( i, new Slice( process( mesh, crossing, 0, k, zr, eps ), zr ) );
		}
		return slices;
	}

	/**
	 * Returns a slice as a list of {@link Contour}s for the triangles of the
	 * specified mesh which indices are in the specified indices array, between
	 * index start (inclusive) and end (not inclusive).
	 *
	 * @param mesh
	 *            the mesh to slice.
	 * @param indices
	 *            the triangle indices.
	 * @param start
	 *            the start index in the triangles indices.
	 * @param end
	 *            the end index (not inclusive) in the triangle indices.
	 * @return a new list of {@link Contour}s.
	 */
	private static List< Contour > process( final Mesh mesh, final int[] indices, final int start, final int end,
			final double zr, final double eps )
	{

		// Deal with intersecting triangle.
		final ArrayList< Segment > segments = new ArrayList<>();
		for ( int i = start; i < end; i++ )
		{
			final int id = indices[ i ];
			final Segment segment = triangleIntersection( mesh, id, zr, eps );
			if ( segment != null )
				segments.add( segment );
		}

		// Sort segments by first edge.
		Collections.sort( segments );

		// Build contours from segments.
		final List< Contour > contours = new ArrayList<>();
		while ( !segments.isEmpty() )
		{
			final Segment first = segments.remove( 0 );
			if ( segments.isEmpty() )
				throw noCloseException( first.eb, 1, zr );

			// Contour coordinates.
			final TDoubleArrayList x = new TDoubleArrayList();
			final TDoubleArrayList y = new TDoubleArrayList();
			// Normals of triangles projected on XY.
			final TDoubleArrayList nx = new TDoubleArrayList();
			final TDoubleArrayList ny = new TDoubleArrayList();

			// Init.
			x.add( first.xa );
			y.add( first.ya );
			nx.add( first.nx );
			ny.add( first.ny );
			boolean isClosed = false;
			Segment match = new Segment( Double.NaN, Double.NaN, first.eb, -1, Double.NaN, Double.NaN );
			final long endEdge = first.ea;

			// Grow contour.
			while ( !isClosed )
			{
				final int i = Collections.binarySearch( segments, match );
				if ( i < 0 )
					throw noCloseException( match.ea, x.size(), zr );

				final Segment segment = segments.remove( i );
				x.add( segment.xa );
				y.add( segment.ya );
				nx.add( segment.nx );
				ny.add( segment.ny );

					match = new Segment( Double.NaN, Double.NaN, segment.eb, -1, Double.NaN, Double.NaN );
				if ( segment.eb == endEdge )
					isClosed = true;
			}

			// Big enough?
			if ( x.size() < 3 )
				continue;

			/*
			 * Outer contours are traversed CCW (positive signed area) when the
			 * mesh normals point outward; contours bordering a hole are CW.
			 */
			final boolean isInterior = Contour.signedArea( x, y ) > 0;

			// Add it to the slice.
			contours.add( new Contour( x, y, nx, ny, isInterior ) );
		}
		return contours;
	}

	/**
	 * Slice a mesh by a Z-plane.
	 *
	 * @param mesh
	 *            the mesh to slice. Not modified.
	 * @param z
	 *            The Z position of the XY plane to slice through.
	 * @param zScale
	 *            some scale in Z (such as the pixel size in Z), used to shift
	 *            the vertices and Z-plane position by a small fraction of this
	 *            size.
	 * @return the section of the mesh at the specified Z position, returned as
	 *         a collection of {@link Contour} objects.
	 */
	public static Slice slice( final Mesh mesh, final double z, final double zScale )
	{
		// Slice plane to odd multiples of eps.
		final double eps = EPS * zScale;
		final double zr = mround( z, eps, 2, 1 );

		final Triangles triangles = mesh.triangles();
		final Vertices vertices = mesh.vertices();

		final TIntArrayList intersecting = new TIntArrayList();
		for ( long f = 0; f < triangles.sizel(); f++ )
		{
			final long v0 = triangles.vertex0( f );
			final long v1 = triangles.vertex1( f );
			final long v2 = triangles.vertex2( f );

			final double minZ = minZ( vertices, v0, v1, v2, eps );
			if ( minZ > zr )
				continue;
			final double maxZ = maxZ( vertices, v0, v1, v2, eps );
			if ( maxZ < zr )
				continue;

			intersecting.add( ( int ) f );
		}
		final List< Contour > contours = process( mesh, intersecting.toArray(), 0, intersecting.size(), zr, eps );
		return new Slice( contours, zr );
	}

	private static IllegalStateException noCloseException( final long edge, final int chainSize, final double zr )
	{
		return new IllegalStateException( "No segment starts on edge " + edge + ": contour chain of " + chainSize
				+ " segments fails to close at Z = " + zr + ". The mesh is probably not two-manifold." );
	}

	private static Segment triangleIntersection( final Mesh mesh, final long id, final double z, final double eps )
	{
		final long v0 = mesh.triangles().vertex0( id );
		final long v1 = mesh.triangles().vertex1( id );
		final long v2 = mesh.triangles().vertex2( id );

		final double x0 = mesh.vertices().x( v0 );
		final double x1 = mesh.vertices().x( v1 );
		final double x2 = mesh.vertices().x( v2 );
		final double y0 = mesh.vertices().y( v0 );
		final double y1 = mesh.vertices().y( v1 );
		final double y2 = mesh.vertices().y( v2 );
		final double z0 = mround( mesh.vertices().z( v0 ), eps, 2, 0 );
		final double z1 = mround( mesh.vertices().z( v1 ), eps, 2, 0 );
		final double z2 = mround( mesh.vertices().z( v2 ), eps, 2, 0 );

		/*
		 * Triangle orientation. Cross product between plane normal and triangle
		 * normal.
		 */
		final double nx = mesh.triangles().nx( id );
		final double ny = mesh.triangles().ny( id );
		final double nz = mesh.triangles().nz( id );
		final double[] cross = new double[ 3 ]; // holder for cross product.
		MeshUtil.cross( 0, 0, 1., nx, ny, nz, cross );

		/*
		 * Because we shifted the vertices Z and the intersecting plane
		 * position, we are sure we are not crossing any vertex.
		 *
		 * Crossing two edges, but what ones?
		 */
		// v0 -> v1
		final double[] ei0 = edgeIntersection( x0, y0, z0, x1, y1, z1, z );
		// v0 -> v2
		final double[] ei1 = edgeIntersection( x0, y0, z0, x2, y2, z2, z );
		// v1 -> v2
		final double[] ei2 = edgeIntersection( x1, y1, z1, x2, y2, z2, z );

		final double xa;
		final double xb;
		final double ya;
		final double yb;
		final long ea;
		final long eb;
		if ( ei0 == null ) // not v0 -> v1
		{
			xa = ei1[ 0 ];
			ya = ei1[ 1 ];
			xb = ei2[ 0 ];
			yb = ei2[ 1 ];
			ea = MeshUtil.edgeID( ( int ) v2, ( int ) v0 );
			eb = MeshUtil.edgeID( ( int ) v1, ( int ) v2 );
		}
		else if ( ei1 == null ) // not v0 -> v2
		{
			xa = ei2[ 0 ];
			ya = ei2[ 1 ];
			xb = ei0[ 0 ];
			yb = ei0[ 1 ];
			ea = MeshUtil.edgeID( ( int ) v1, ( int ) v2 );
			eb = MeshUtil.edgeID( ( int ) v0, ( int ) v1 );
		}
		else // not v1 -> v2
		{
			xa = ei0[ 0 ];
			ya = ei0[ 1 ];
			xb = ei1[ 0 ];
			yb = ei1[ 1 ];
			ea = MeshUtil.edgeID( ( int ) v0, ( int ) v1 );
			eb = MeshUtil.edgeID( ( int ) v2, ( int ) v0 );
		}

		// Careful about segment orientation.
		final double dx = xb - xa;
		final double dy = yb - ya;
		final double d = MeshUtil.dotProduct( cross[ 0 ], cross[ 1 ], cross[ 2 ], dx, dy, 0 );
		if ( d > 0 )
		{
			return new Segment( xa, ya, ea, eb, nx, ny );
		}
		else
		{
			// Flip.
			return new Segment( xb, yb, eb, ea, nx, ny );
		}
	}

	static final class Segment implements Comparable< Segment >
	{

		final long ea;

		final long eb;

		final double xa;

		final double ya;

		/** Normal at that segment. */
		final double nx;

		/** Normal at that segment. */
		final double ny;

		Segment( final double xa, final double ya, final long ea, final long eb, final double nx, final double ny )
		{
			this.xa = xa;
			this.ya = ya;
			this.ea = ea;
			this.eb = eb;
			this.nx = nx;
			this.ny = ny;
		}

		@Override
		public String toString()
		{
			return String.format( "S %d -> %d", ea, eb );
		}

		@Override
		public int compareTo( final Segment o )
		{
			return ( ea < o.ea ) ? -1 : ( ea == o.ea ) ? 0 : 1;
		}
	}

	private static double[] edgeIntersection( final double xs, final double ys, final double zs, final double xt,
			final double yt, final double zt, final double z )
	{
		if ( ( zs > z && zt > z ) || ( zs < z && zt < z ) )
			return null;

		assert ( zs != zt );
		final double t = ( z - zs ) / ( zt - zs );
		final double x = xs + t * ( xt - xs );
		final double y = ys + t * ( yt - ys );
		return new double[] { x, y };
	}
}
