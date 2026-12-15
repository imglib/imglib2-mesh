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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Iterator;
import java.util.List;

import org.junit.Test;

import net.imglib2.Cursor;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.impl.naive.NaiveDoubleMesh;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tests {@link ZSlicer} against analytic ground truth.
 *
 * @author Jean-Yves Tinevez
 */
public class ZSlicerTest
{

	@Test
	public void testSphereSlices()
	{
		final double r = 10, c = 15.5;
		final Mesh mesh = mesh( 32, ( dx, dy, dz ) -> r * r - ( dx * dx + dy * dy + dz * dz ) );
		final double[] zs = { c - r - 2, c - r + 1, c, c + r - 1, c + r + 2 };
		final List< Slice > slices = ZSlicer.slices( mesh, zs, 1.0 );
		assertEquals( 5, slices.size() );
		// No contour below and above the sphere.
		assertEquals( 0, slices.get( 0 ).size() );
		assertEquals( 0, slices.get( 4 ).size() );
		// One closed outer contour elsewhere, classified as interior.
		for ( int i = 1; i <= 3; i++ )
		{
			assertEquals( 1, slices.get( i ).size() );
			assertTrue( slices.get( i ).iterator().next().isInterior() );
		}
		// Equator area against analytic value.
		final double area = slices.get( 2 ).iterator().next().area();
		assertEquals( Math.PI * r * r, area, Math.PI * r * r * 0.02 );
	}

	@Test
	public void testTorusContours()
	{
		final double R = 20, rr = 8, c = 31.5;
		final Mesh mesh = mesh( 64, ( dx, dy, dz ) -> {
			final double rho = Math.sqrt( dx * dx + dy * dy );
			return rr * rr - ( ( rho - R ) * ( rho - R ) + dz * dz );
		} );
		final Slice slice = ZSlicer.slices( mesh, new double[] { c }, 1.0 ).get( 0 );
		// Equatorial plane of a torus: annulus -> outer contour + hole.
		assertEquals( 2, slice.size() );
		final Iterator< Contour > it = slice.iterator();
		final Contour outer = it.next();
		final Contour hole = it.next();
		// Sorted by decreasing area; outer limits the interior, hole does not.
		assertTrue( outer.area() > hole.area() );
		assertTrue( outer.isInterior() );
		assertFalse( hole.isInterior() );
		assertEquals( Math.PI * ( R + rr ) * ( R + rr ), outer.area(), outer.area() * 0.02 );
		assertEquals( Math.PI * ( R - rr ) * ( R - rr ), hole.area(), hole.area() * 0.02 );
	}

	@Test
	public void testCubeWithHole()
	{
		final double a = 11, holeR = 6, c = 15.5;
		final Mesh mesh = mesh( 32, ( dx, dy, dz ) -> Math.min( a - Math.max( Math.abs( dx ),
				Math.max( Math.abs( dy ), Math.abs( dz ) ) ), dx * dx + dy * dy - holeR * holeR ) );
		final Slice slice = ZSlicer.slices( mesh, new double[] { c }, 1.0 ).get( 0 );
		assertEquals( 2, slice.size() );
		final Iterator< Contour > it = slice.iterator();
		final Contour outer = it.next();
		final Contour hole = it.next();
		assertTrue( outer.isInterior() );
		assertFalse( hole.isInterior() );
		// Axis-aligned faces: the square cross-section is exact.
		assertEquals( 4 * a * a, outer.area(), 1. );
		assertEquals( Math.PI * holeR * holeR, hole.area(), Math.PI * holeR * holeR * 0.02 );
	}

	@Test
	public void testSimplifiedNormalsAreFinite()
	{
		/*
		 * A span whose farthest point is adjacent to its start leaves a
		 * one-point half, whose normal must stay finite (it used to become NaN
		 * through an empty-range mean).
		 */
		final Contour contour = new Contour( true );
		contour.add( 0, 0, 1, 0 );
		contour.add( 0.1, 2, 1, 0 );
		contour.add( 0, 0.5, 1, 0 );
		contour.add( 5, 0, 1, 0 );
		final Contour simple = RamerDouglasPeucker.simplify( contour, 0.1 );
		assertEquals( 4, simple.size() );
		for ( int i = 0; i < simple.size(); i++ )
		{
			assertTrue( Double.isFinite( simple.nx( i ) ) );
			assertTrue( Double.isFinite( simple.ny( i ) ) );
		}
	}

	@Test
	public void testOpenSurfaceThrows()
	{
		// Two triangles sharing one edge: an open strip, not two-manifold.
		final NaiveDoubleMesh open = new NaiveDoubleMesh();
		final long v0 = open.vertices().add( 0, 0, 0 );
		final long v1 = open.vertices().add( 1, 0, 0 );
		final long v2 = open.vertices().add( 1, 1, 2 );
		final long v3 = open.vertices().add( 0, 1, 2 );
		open.triangles().add( v0, v1, v2 );
		open.triangles().add( v0, v2, v3 );
		final BufferMesh oriented = new BufferMesh( 4, 2 );
		Meshes.calculateNormals( open, oriented );
		try
		{
			ZSlicer.slice( oriented, 1.0, 1.0 );
			fail( "Slicing an open surface should throw." );
		}
		catch ( final IllegalStateException e )
		{}
	}

	/**
	 * Builds a mesh from a smooth scalar field with an iso-surface at 0, so
	 * that marching cubes interpolates and the surface is accurate to sub-voxel
	 * level.
	 */
	private interface Field
	{
		double value( double dx, double dy, double dz );
	}

	private static Mesh mesh( final int size, final Field field )
	{
		final net.imglib2.img.array.ArrayImg< DoubleType, ? > img = ArrayImgs.doubles( size, size, size );
		final double c = ( size - 1 ) / 2.;
		final Cursor< DoubleType > cursor = img.localizingCursor();
		while ( cursor.hasNext() )
		{
			cursor.fwd();
			final double dx = cursor.getDoublePosition( 0 ) - c;
			final double dy = cursor.getDoublePosition( 1 ) - c;
			final double dz = cursor.getDoublePosition( 2 ) - c;
			cursor.get().set( field.value( dx, dy, dz ) );
		}
		final BufferMesh deduped = Meshes.removeDuplicateVertices( Meshes.marchingCubes( img, 0. ), 2 );
		final BufferMesh mesh = new BufferMesh( deduped.vertices().size(), deduped.triangles().size() );
		Meshes.calculateNormals( deduped, mesh );
		return mesh;
	}
}
