package net.imglib2.mesh.demo;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.joml.Matrix4f;

import bdv.cache.CacheControl.CacheControls;
import bvv.core.BigVolumeViewer;
import bvv.core.VolumeViewerOptions;
import bvv.core.VolumeViewerPanel;
import bvv.core.util.MatrixMath;
import net.imglib2.RealPoint;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.alg.zslicer.Contour3D;
import net.imglib2.mesh.alg.zslicer.MeshSlicer;
import net.imglib2.mesh.alg.zslicer.Section;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.mesh.io.ply.PLYMeshIO;
import net.imglib2.mesh.view.TranslateMesh;
import net.imglib2.realtransform.AffineTransform3D;

/**
 * Demo: slice the Stanford bunny (libigl repaired version) by 20 parallel
 * planes — an XZ plane rotated by +30 degrees around the Z axis — and display
 * the mesh and the slicing contours side by side in a BVV window. The mesh is
 * shifted along X to the left; the contours stay at their true positions and
 * are colored by plane. The view is rotated by 180 degrees around Y so that the
 * bunny stands upright.
 */
public class BunnySlicingDemo
{

	public static void main( final String... args ) throws Exception
	{

		/*
		 * Load and prepare the bunny.
		 */

		final Mesh raw = PLYMeshIO.open( BunnySlicingDemo.class.getResourceAsStream( "/net/imglib2/mesh/demo/bunny.ply" ) );

		/*
		 * Compact: keep only vertices referenced by a triangle. The mesh might
		 * have isolated vertices, which would crash Meshes.calculateNormals.
		 */
		final int[] remap = new int[ raw.vertices().size() ];
		Arrays.fill( remap, -1 );
		final BufferMesh compact = new BufferMesh( raw.vertices().size(), raw.triangles().size() );
		for ( int t = 0; t < raw.triangles().size(); t++ )
		{
			final int a = raw.triangles().vertex0( t );
			final int b = raw.triangles().vertex1( t );
			final int c = raw.triangles().vertex2( t );
			remap[ a ] = ( remap[ a ] < 0 ) ? ( int ) compact.vertices().add( raw.vertices().xf( a ),
					raw.vertices().yf( a ), raw.vertices().zf( a ) ) : remap[ a ];
			remap[ b ] = ( remap[ b ] < 0 ) ? ( int ) compact.vertices().add( raw.vertices().xf( b ),
					raw.vertices().yf( b ), raw.vertices().zf( b ) ) : remap[ b ];
			remap[ c ] = ( remap[ c ] < 0 ) ? ( int ) compact.vertices().add( raw.vertices().xf( c ),
					raw.vertices().yf( c ), raw.vertices().zf( c ) ) : remap[ c ];
		}
		for ( int t = 0; t < raw.triangles().size(); t++ )
			compact.triangles().add( remap[ raw.triangles().vertex0( t ) ],
					remap[ raw.triangles().vertex1( t ) ],
					remap[ raw.triangles().vertex2( t ) ] );

		final BufferMesh mesh = new BufferMesh( compact.vertices().size(), compact.triangles().size() );
		Meshes.calculateNormals( compact, mesh );
		System.out.println( "bunny: " + mesh.vertices().size() + " vertices, "
				+ mesh.triangles().size() + " triangles" );

		/*
		 * Slice by 20 parallel planes: an XZ plane rotated by +30 degrees
		 * around the Z axis. The plane positions span the actual extent of the
		 * mesh along the normal.
		 */

		final double theta = Math.PI / 6.; // 30 degrees.
		final double[] n = new double[] { -Math.sin( theta ), Math.cos( theta ), 0. };
		final double scale = 0.001; // eps = 4e-4 * scale, for a mesh extent
									// ~0.2.

		double min = Double.POSITIVE_INFINITY;
		double max = Double.NEGATIVE_INFINITY;
		for ( int v = 0; v < mesh.vertices().size(); v++ )
		{
			final double d = n[ 0 ] * mesh.vertices().xf( v ) + n[ 1 ] * mesh.vertices().yf( v );
			min = Math.min( min, d );
			max = Math.max( max, d );
		}
		final int nPlanes = 20;
		final double margin = 0.02 * ( max - min );
		final double[] zs = new double[ nPlanes ];
		for ( int i = 0; i < nPlanes; i++ )
			zs[ i ] = min + margin + ( max - min - 2 * margin ) * i / ( nPlanes - 1. );

		System.out.println( "slicing " + nPlanes + " planes ..." );
		final List< Section > sections = MeshSlicer.slices( mesh, n, scale, zs );

		/*
		 * Collect the contour loops in world coordinates, and their colors, one
		 * color per plane.
		 */

		final List< float[] > loops = new ArrayList<>();
		final List< float[] > normals = new ArrayList<>();
		final List< Color > colors = new ArrayList<>();
		for ( int i = 0; i < sections.size(); i++ )
		{
			final Color color = Color.getHSBColor( i / ( float ) nPlanes, 0.85f, 0.95f );
			for ( final Contour3D contour : sections.get( i ) )
			{
				final float[] points = new float[ 3 * contour.size() ];
				final float[] dirs = new float[ 3 * contour.size() ];
				final double[] nrm = new double[ 3 ];
				for ( int k = 0; k < contour.size(); k++ )
				{
					points[ 3 * k ] = ( float ) contour.x( k );
					points[ 3 * k + 1 ] = ( float ) contour.y( k );
					points[ 3 * k + 2 ] = ( float ) contour.z( k );
					contour.normal( k, nrm );
					final double m = Math.sqrt( nrm[ 0 ] * nrm[ 0 ] + nrm[ 1 ] * nrm[ 1 ] + nrm[ 2 ] * nrm[ 2 ] );
					if ( m > 1e-8 )
					{
						dirs[ 3 * k ] = ( float ) ( nrm[ 0 ] / m );
						dirs[ 3 * k + 1 ] = ( float ) ( nrm[ 1 ] / m );
						dirs[ 3 * k + 2 ] = ( float ) ( nrm[ 2 ] / m );
					}
					else
					{
						dirs[ 3 * k ] = ( float ) n[ 0 ];
						dirs[ 3 * k + 1 ] = ( float ) n[ 1 ];
						dirs[ 3 * k + 2 ] = ( float ) n[ 2 ];
					}
				}
				loops.add( points );
				normals.add( dirs );
				colors.add( color );
			}
		}
		System.out.println( sections.size() + " sections, " + loops.size() + " contours" );

		/*
		 * The display mesh is a copy shifted along X, so that the panels appear
		 * side by side: the wireframe one panel width to the left of the mesh,
		 * itself to the left of the contours.
		 */

		double xMin = Double.POSITIVE_INFINITY;
		double xMax = Double.NEGATIVE_INFINITY;
		double yMin = Double.POSITIVE_INFINITY;
		double yMax = Double.NEGATIVE_INFINITY;
		double zMin = Double.POSITIVE_INFINITY;
		double zMax = Double.NEGATIVE_INFINITY;
		for ( int v = 0; v < mesh.vertices().size(); v++ )
		{
			xMin = Math.min( xMin, mesh.vertices().xf( v ) );
			xMax = Math.max( xMax, mesh.vertices().xf( v ) );
			yMin = Math.min( yMin, mesh.vertices().yf( v ) );
			yMax = Math.max( yMax, mesh.vertices().yf( v ) );
			zMin = Math.min( zMin, mesh.vertices().zf( v ) );
			zMax = Math.max( zMax, mesh.vertices().zf( v ) );
		}
		final double gap = 0.1 * ( xMax - xMin );
		final double dx = xMax - xMin + gap; // how far the mesh copy is
												// shifted.
		final Mesh shifted = TranslateMesh.translate( mesh, RealPoint.wrap( new double[] { -dx, 0., 0. } ) );
		final BufferMesh displayMesh = new BufferMesh( shifted.vertices().size(), shifted.triangles().size() );
		Meshes.copy( shifted, displayMesh );

		/*
		 * The wireframe panel: the mesh shifted one more panel width to the
		 * left, to be drawn as white edges only.
		 */
		final Mesh shiftedWire = TranslateMesh.translate( mesh, RealPoint.wrap( new double[] { -2 * dx, 0., 0. } ) );
		final BufferMesh wireMesh = new BufferMesh( shiftedWire.vertices().size(), shiftedWire.triangles().size() );
		Meshes.copy( shiftedWire, wireMesh );

		/*
		 * A second copy of the contours, overlaid on the mesh: shifted like the
		 * mesh copy, and lifted a bit off the surface along the local contour
		 * normal, so that the depth test does not swallow them in the mesh.
		 */
		final double delta = 1e-3;
		final List< float[] > overlayLoops = new ArrayList<>( loops.size() );
		final List< Color > overlayColors = new ArrayList<>( loops.size() );
		for ( int i = 0; i < loops.size(); i++ )
		{
			final float[] src = loops.get( i );
			final float[] dir = normals.get( i );
			final float[] dst = new float[ src.length ];
			for ( int k = 0; k < src.length; k += 3 )
			{
				dst[ k ] = ( float ) ( src[ k ] - dx + delta * dir[ k ] );
				dst[ k + 1 ] = ( float ) ( src[ k + 1 ] + delta * dir[ k + 1 ] );
				dst[ k + 2 ] = ( float ) ( src[ k + 2 ] + delta * dir[ k + 2 ] );
			}
			overlayLoops.add( dst );
			overlayColors.add( colors.get( i ) );
		}

		/*
		 * Wireframe of the mesh: drawn by BvvWireframe as GL_LINES over the
		 * shifted mesh copy. The mesh is drawn with a polygon offset, so the
		 * edges at the exact surface position win the depth test.
		 */

		/*
		 * Scene bounds: the union of the three panels.
		 */

		final double sceneMinX = xMin - 2 * dx;
		final double sceneMaxX = xMax;
		final double sceneCenterX = 0.5 * ( sceneMinX + sceneMaxX );
		final double sceneCenterY = 0.5 * ( yMin + yMax );
		final double sceneWidthX = sceneMaxX - sceneMinX;
		final double sceneWidthY = yMax - yMin;

		/*
		 * The BVV window.
		 */

		final VolumeViewerOptions options = VolumeViewerOptions.options()
				.renderWidth( 1024 )
				.renderHeight( 1024 )
				.width( 900 )
				.height( 900 );
		final BigVolumeViewer bvv = new BigVolumeViewer(
				Collections.emptyList(),
				Collections.emptyList(),
				1,
				new CacheControls(),
				"Bunny slicing demo",
				options );
		final VolumeViewerPanel viewer = bvv.getViewer();

		final BvvMesh bvvMesh = new BvvMesh( displayMesh, new Color( 0.75f, 0.75f, 0.78f ) );
		final BvvWireframe bvvWire = new BvvWireframe( wireMesh, Color.WHITE );
		final BvvLines bvvLines = new BvvLines( loops, colors );
		final BvvLines bvvOverlay = new BvvLines( overlayLoops, overlayColors, true );

		viewer.setRenderScene( ( gl, data ) -> {
			final Matrix4f pvm = new Matrix4f( data.getPv() );
			final Matrix4f view = MatrixMath.affine( data.getRenderTransformWorldToScreen(), new Matrix4f() );
			final Matrix4f vm = MatrixMath.screen( data.getDCam(), data.getScreenWidth(), data.getScreenHeight(),
					new Matrix4f() ).mul( view );
			final float rw = ( float ) data.getScreenWidth();
			final float rh = ( float ) data.getScreenHeight();
			bvvMesh.draw( gl, pvm, vm );
			bvvWire.draw( gl, pvm, vm );
			bvvOverlay.draw( gl, pvm, rw, rh );
			bvvLines.draw( gl, pvm, rw, rh );
		} );

		/*
		 * Initial camera: look at the scene center, scale to fit. The view is
		 * rotated by 180 degrees around the Y axis, so that the bunny stands
		 * upright.
		 */
		final int w = options.values.getWidth();
		final int h = options.values.getHeight();
		final double cX = w / 2., cY = h / 2.;
		final double s = Math.min( cX / ( sceneWidthX / 2. ), cY / ( sceneWidthY / 2. ) ) * 0.9;
		final AffineTransform3D viewerTransform = new AffineTransform3D();
		viewerTransform.rotate( 0, Math.PI );
		viewerTransform.scale( s );
		viewerTransform.set( cX - s * sceneCenterX, 0, 3 );
		viewerTransform.set( cY + s * sceneCenterY, 1, 3 );
		viewer.state().setViewerTransform( viewerTransform );

		bvv.getViewerFrame().setVisible( true );
		System.out.println( "window open; close it to quit." );
	}
}
