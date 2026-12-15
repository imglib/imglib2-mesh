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
package net.imglib2.mesh.demo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.joml.Matrix4f;
import org.scijava.ui.behaviour.DragBehaviour;
import org.scijava.ui.behaviour.GlobalKeyEventDispatcher;
import org.scijava.ui.behaviour.ScrollBehaviour;
import org.scijava.ui.behaviour.io.InputTriggerConfig;
import org.scijava.ui.behaviour.util.Behaviours;
import org.scijava.ui.behaviour.util.TriggerBehaviourBindings;

import bdv.TransformEventHandler3D;
import bdv.cache.CacheControl.CacheControls;
import bdv.viewer.animate.TextOverlayAnimator;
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
		 * Slicing parameters, changed interactively: shift + left-drag rotates
		 * the cut direction (theta) and tips the plane (phi); z + wheel changes
		 * the number of planes; ctrl + wheel shifts the plane family along the
		 * normal (the origin, as a fraction of the mesh extent). See
		 * updateSlices below.
		 */
		final double scale = 0.001;
		// eps = 4e-4 * scale, for a mesh extent ~0.2.
		final int[] nPlanes = { 20 };
		final double[] origin = { 0. };
		final double[] angles = { Math.PI / 6., 0. }; // theta, phi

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
		 * normal. Built in updateSlices below.
		 */
		final double delta = 1e-3;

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
				.height( 900 )
				// Remove some of the mapping taken by BVV, so that they don't fire with our triggers.
				.transformEventHandlerFactory( ( state ) -> new TransformEventHandler3D( state )
				{
					@Override
					public void install( final Behaviours behaviours )
					{
						super.install( behaviours );
						behaviours.getBehaviourMap().remove( TransformEventHandler3D.DRAG_ROTATE_FAST );
						behaviours.getBehaviourMap().remove( TransformEventHandler3D.SCROLL_Z_SLOW );
					}
				} );

		/*
		 * Register the global key-event dispatcher, as Fiji does at startup.
		 * Without it, modifier keys are only tracked while the canvas has
		 * focus, so a shift held before clicking is invisible to trigger
		 * matching: 'shift button1' would never fire.
		 */
		KeyboardFocusManager.getCurrentKeyboardFocusManager()
				.addKeyEventDispatcher( GlobalKeyEventDispatcher.getInstance() );
		final BigVolumeViewer bvv = new BigVolumeViewer(
				Collections.emptyList(),
				Collections.emptyList(),
				1,
				new CacheControls(),
				"Bunny slicing demo",
				options );
		final VolumeViewerPanel viewer = bvv.getViewer();

		final MyTextAnimator msg = new MyTextAnimator();
		viewer.addOverlayAnimator( msg );

		final BvvMesh bvvMesh = new BvvMesh( displayMesh, new Color( 0.75f, 0.75f, 0.78f ) );
		final BvvWireframe bvvWire = new BvvWireframe( wireMesh, Color.WHITE );
		final BvvLines bvvLines = new BvvLines( Collections.emptyList(), Collections.emptyList() );
		final BvvLines bvvOverlay = new BvvLines( Collections.emptyList(), Collections.emptyList(), true );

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

		// Initial slicing, then live update on shift + left-drag.
		updateSlices( mesh, angles[ 0 ], angles[ 1 ], scale, nPlanes[ 0 ], origin[ 0 ], dx, delta, bvvLines, bvvOverlay );

		final double dragSpeed = 0.005; // radians per pixel.
		final int[] lastXY = new int[ 2 ];
		final TriggerBehaviourBindings triggerbindings = bvv.getViewerFrame().getTriggerbindings();
		final Behaviours sliceBehaviours = new Behaviours( new InputTriggerConfig(), "slice" );
		sliceBehaviours.behaviour( new DragBehaviour()
		{
			@Override
			public void init( final int x, final int y )
			{
				lastXY[ 0 ] = x;
				lastXY[ 1 ] = y;
			}

			@Override
			public void drag( final int x, final int y )
			{
				angles[ 0 ] += ( x - lastXY[ 0 ] ) * dragSpeed;
				angles[ 1 ] = Math.max( -Math.PI / 3., Math.min( Math.PI / 3.,
						angles[ 1 ] + ( y - lastXY[ 1 ] ) * dragSpeed ) );
				lastXY[ 0 ] = x;
				lastXY[ 1 ] = y;
				final long resliceTime = updateSlices( mesh, angles[ 0 ], angles[ 1 ], scale, nPlanes[ 0 ], origin[ 0 ], dx, delta, bvvLines, bvvOverlay );
				msg.setText( String.format( "slicing time: %.2f ms", resliceTime * 1e-6 ) );
				viewer.requestRepaint();
			}

			@Override
			public void end( final int x, final int y )
			{}
		}, "slice plane", "shift button1" );

		/*
		 * z + wheel: the number of slicing planes. Scroll up adds planes.
		 */
		final double[] nWheelAcc = { 0. };
		sliceBehaviours.behaviour( new ScrollBehaviour()
		{
			@Override
			public void scroll( final double wheelRotation, final boolean isHorizontal, final int x, final int y )
			{
				if ( isHorizontal )
					return;
				nWheelAcc[ 0 ] += wheelRotation;
				final int step = ( int ) nWheelAcc[ 0 ];
				if ( step == 0 )
					return;
				nWheelAcc[ 0 ] -= step;
				nPlanes[ 0 ] = Math.max( 1, Math.min( 200, nPlanes[ 0 ] - step ) );
				final long resliceTime = updateSlices( mesh, angles[ 0 ], angles[ 1 ], scale, nPlanes[ 0 ], origin[ 0 ], dx, delta, bvvLines, bvvOverlay );
				msg.setText( String.format( "slicing time: %.2f ms", resliceTime * 1e-6 ) );
				viewer.requestRepaint();
			}
		}, "number of slices", "Z scroll" );

		/*
		 * ctrl + wheel: shift the planes.
		 */
		sliceBehaviours.behaviour( new ScrollBehaviour()
		{
			@Override
			public void scroll( final double wheelRotation, final boolean isHorizontal, final int x, final int y )
			{
				if ( isHorizontal )
					return;
				origin[ 0 ] += 0.01 * wheelRotation;
				final long resliceTime = updateSlices( mesh, angles[ 0 ], angles[ 1 ], scale, nPlanes[ 0 ], origin[ 0 ], dx, delta, bvvLines, bvvOverlay );
				msg.setText( String.format( "slicing time: %.2f ms", resliceTime * 1e-6 ) );
				viewer.requestRepaint();
			}
		}, "slice origin", "ctrl scroll" );

		sliceBehaviours.install( triggerbindings, "slice" );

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
		System.out.println( "Window open; close it to quit." );
		System.out.println( " - shift + drag: change the slicing orientation " );
		System.out.println( " - z + wheel: change the number of slicing planes " );
		System.out.println( " - ctrl + wheel: shift the slicing planes along the normal " );
	}

	/**
	 * Slices the mesh by {@code nPlanes} parallel planes with normal. A lot of
	 * gymnastics to keep the color of the contours, 'as they move'.
	 * 
	 * @return the time spent slicing the mesh, in nanoseconds.
	 */
	private static long updateSlices(
			final Mesh mesh,
			final double theta,
			final double phi,
			final double scale,
			final int nPlanes,
			final double origin,
			final double dx,
			final double delta,
			final BvvLines bvvLines,
			final BvvLines bvvOverlay )
	{
		final double[] n = new double[] {
				-Math.sin( theta ) * Math.cos( phi ),
				Math.cos( theta ) * Math.cos( phi ),
				Math.sin( phi ) };

		/*
		 * Plane positions span the actual extent of the mesh along the normal.
		 */
		double min = Double.POSITIVE_INFINITY;
		double max = Double.NEGATIVE_INFINITY;
		for ( int v = 0; v < mesh.vertices().size(); v++ )
		{
			final double d = n[ 0 ] * mesh.vertices().xf( v )
					+ n[ 1 ] * mesh.vertices().yf( v )
					+ n[ 2 ] * mesh.vertices().zf( v );
			min = Math.min( min, d );
			max = Math.max( max, d );
		}
		final double margin = 0.02 * ( max - min );
		final double spacing = ( max - min - 2 * margin ) / nPlanes;
		final double frac = origin - Math.floor( origin );
		// wraps modulo the spacing. important for the color.

		final double[] zs = new double[ nPlanes ];
		for ( int i = 0; i < nPlanes; i++ )
			zs[ i ] = min + margin + ( i + frac ) * spacing;

		final long start = System.nanoTime();
		final List< Section > sections = MeshSlicer.slices( mesh, n, scale, zs );
		final long end = System.nanoTime();

		/*
		 * Collect the contour loops in world coordinates, and their colors, one
		 * color per plane.
		 */
		final List< float[] > loops = new ArrayList<>();
		final List< float[] > normals = new ArrayList<>();
		final List< Color > colors = new ArrayList<>();
		for ( int i = 0; i < sections.size(); i++ )
		{
			/*
			 * Hue attached to the belt coordinate: at each wrap of the origin,
			 * the palette shifts by one slot, so the contour that leaves at
			 * one end is replaced by one with its color at the other end, and
			 * every contour keeps its color while it moves.
			 */
			final int wraps = ( int ) Math.floor( origin );
			final int c = ( ( i - wraps ) % nPlanes + nPlanes ) % nPlanes;
			final Color color = Color.getHSBColor( c / ( float ) nPlanes, 0.85f, 0.95f );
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

		/*
		 * The overlay copy: shifted like the mesh panel, lifted along the local
		 * contour normal, so that the depth test does not swallow it in the
		 * mesh.
		 */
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

		bvvLines.update( loops, colors );
		bvvOverlay.update( overlayLoops, overlayColors );
		return end - start;
	}

	private static class MyTextAnimator extends TextOverlayAnimator
	{

		private String text = " ";

		private long setTime;

		private final double duration = 500;

		public MyTextAnimator(  )
		{
			super( " ", 100, TextPosition.BOTTOM_RIGHT, 0, 0.5 );
		}
		
		@Override
		public void paint( final Graphics2D g, final long time )
		{
			setTime( time );

			final FontRenderContext frc = g.getFontRenderContext();
			final TextLayout layout = new TextLayout( text, font, frc );
			final Rectangle2D bounds = layout.getBounds();
			final float x, y;
			if ( position == TextPosition.BOTTOM_RIGHT )
			{
				x = ( float ) ( g.getClipBounds().getWidth() - bounds.getWidth() - 10 );
				y = ( float ) ( g.getClipBounds().getHeight() - 10 );
			}
			else // if ( position == TextPosition.CENTER )
			{
				x = ( float ) ( g.getClipBounds().getWidth() - bounds.getWidth() ) / 2;
				y = ( float ) ( g.getClipBounds().getHeight() - bounds.getHeight() ) / 2;
			}

			double t = ( time - setTime ) / duration;
			if ( t >= 1 )
				t = 1;
			else
				t = cos( cos( t ) );

			final float alpha;
			if ( t <= fadeInTime )
				alpha = ( float ) Math.sin( ( Math.PI / 2 ) * t / fadeInTime );
			else if ( t >= 1.0 - fadeOutTime )
				alpha = ( float ) Math.sin( ( Math.PI / 2 ) * ( 1.0 - t ) / ( fadeOutTime ) );
			else
				alpha = 1;

			g.setColor( new Color( 1f, 1f, 1f, alpha ) );
			layout.draw( g, x, y );
		}

		private static final double cos( final double t )
		{
			return 0.5 - 0.5 * Math.cos( Math.PI * t );
		}

		public void setText( final String text )
		{
			this.text = text;
			this.setTime = System.currentTimeMillis();
		}
		
		@Override
		public boolean isComplete()
		{
			return false;
		}

	}
}
