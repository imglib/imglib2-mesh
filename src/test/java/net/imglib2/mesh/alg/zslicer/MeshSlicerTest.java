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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Iterator;
import java.util.List;

import org.junit.Test;

import net.imglib2.Cursor;
import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.type.numeric.real.DoubleType;

public class MeshSlicerTest
{

	@Test
	public void testTiltedPlaneThroughSphere()
	{
		final double r = 10, c = 15.5;
		final Mesh mesh = mesh( 32, ( dx, dy, dz ) -> r * r - ( dx * dx + dy * dy + dz * dz ) );
		// A plane with normal ( 1, 1, 1 ) through the center cuts a great circle.
		final double n0 = 1. / Math.sqrt( 3 );
		final double z = ( c + c + c ) * n0;
		final Section section = MeshSlicer.slice( mesh, new double[] { 1, 1, 1 }, 1.0, z );
		assertEquals( 1, section.size() );
		final Contour3D contour = section.iterator().next();
		assertTrue( contour.isInterior() );
		assertEquals( Math.PI * r * r, contour.area(), Math.PI * r * r * 0.02 );
	}

	@Test
	public void testWorldCoordinatesOnSphere()
	{
		final double r = 10, c = 15.5;
		final Mesh mesh = mesh( 32, ( dx, dy, dz ) -> r * r - ( dx * dx + dy * dy + dz * dz ) );
		final double n0 = 1. / Math.sqrt( 3 );
		final double z = ( c + c + c ) * n0;
		final Section section = MeshSlicer.slice( mesh, new double[] { 1, 1, 1 }, 1.0, z );
		final Contour3D contour = section.iterator().next();
		// World points must lie in the plane, and on the sphere.
		for ( int i = 0; i < contour.size(); i++ )
		{
			final double x = contour.x( i );
			final double y = contour.y( i );
			final double zz = contour.z( i );
			assertEquals( section.z(), x * n0 + y * n0 + zz * n0, 1e-9 );
			final double dx = x - c, dy = y - c, dz = zz - c;
			assertEquals( r, Math.sqrt( dx * dx + dy * dy + dz * dz ), r * 0.02 );
		}
		/*
		 * World contour normals must lie in the plane, and be perpendicular to
		 * the contour edge they bound: the normal at point k is the face normal
		 * of the segment k -> k+1.
		 */
		final double[] nrm = new double[ 3 ];
		for ( int i = 0, j = contour.size() - 1; i < contour.size(); j = i++ )
		{
			contour.normal( j, nrm );
			assertEquals( 0., nrm[ 0 ] + nrm[ 1 ] + nrm[ 2 ], 1e-9 );
			final double dx = contour.x( i ) - contour.x( j );
			final double dy = contour.y( i ) - contour.y( j );
			final double dz = contour.z( i ) - contour.z( j );
			final double dot = nrm[ 0 ] * dx + nrm[ 1 ] * dy + nrm[ 2 ] * dz;
			final double nlen = Math.sqrt( nrm[ 0 ] * nrm[ 0 ] + nrm[ 1 ] * nrm[ 1 ] + nrm[ 2 ] * nrm[ 2 ] );
			final double dlen = Math.sqrt( dx * dx + dy * dy + dz * dz );
			/*
			 * The segment endpoints are interpolated on the rounded Z grid, so
			 * the perpendicularity holds only up to ~eps / edge length.
			 */
			assertTrue( Math.abs( dot ) < 1e-3 * nlen * dlen );
		}
	}

	@Test
	public void testAxisNormalsMatchZSlicer()
	{
		final double r = 10, c = 15.5;
		final Mesh mesh = mesh( 32, ( dx, dy, dz ) -> r * r - ( dx * dx + dy * dy + dz * dz ) );
		final double[] zs = { c - r + 1, c, c + r - 1 };
		final List< Slice > zSlices = ZSlicer.slices( mesh, zs, 1.0 );
		for ( int i = 0; i < zs.length; i++ )
		{
			final Section axis = MeshSlicer.slice( mesh, new double[] { 0, 0, 1 }, 1.0, zs[ i ] );
			assertEquals( zSlices.get( i ).size(), axis.size() );
			assertEquals( zSlices.get( i ).z(), axis.z(), 1e-9 );
			// For n = +Z the world mapping is the identity.
			final Iterator< Contour > it1 = zSlices.get( i ).iterator();
			final Iterator< Contour3D > it2 = axis.iterator();
			while ( it1.hasNext() )
			{
				final Contour pc = it1.next();
				final Contour3D wc = it2.next();
				assertEquals( pc.area(), wc.area(), 1e-9 );
				for ( int k = 0; k < pc.size(); k++ )
				{
					assertEquals( pc.x( k ), wc.x( k ), 1e-9 );
					assertEquals( pc.y( k ), wc.y( k ), 1e-9 );
					assertEquals( zSlices.get( i ).z(), wc.z( k ), 1e-9 );
				}
			}
		}
		// Same for a Y-oriented plane: a great circle as well.
		final Section ys = MeshSlicer.slice( mesh, new double[] { 0, 1, 0 }, 1.0, c );
		assertEquals( 1, ys.size() );
		assertEquals( Math.PI * r * r, ys.iterator().next().area(), Math.PI * r * r * 0.02 );
	}

	@Test
	public void testZeroNormalThrows()
	{
		try
		{
			MeshSlicer.slice( mesh( 16, ( dx, dy, dz ) -> 1. ), new double[] { 0, 0, 0 }, 1.0, 0. );
			fail( "A zero plane normal should throw." );
		}
		catch ( final IllegalArgumentException e )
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
		final Img< DoubleType > img = ArrayImgs.doubles( size, size, size );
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
