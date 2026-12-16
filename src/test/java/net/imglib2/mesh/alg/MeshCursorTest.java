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
package net.imglib2.mesh.alg;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import net.imglib2.Cursor;
import net.imglib2.FinalInterval;
import net.imglib2.IterableInterval;
import net.imglib2.converter.RealTypeConverters;
import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.impl.naive.NaiveDoubleMesh;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.roi.Mask;
import net.imglib2.roi.Masks;
import net.imglib2.roi.Regions;
import net.imglib2.roi.geom.GeomMasks;
import net.imglib2.roi.geom.real.WritableEllipsoid;
import net.imglib2.type.logic.BitType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.util.Util;
import net.imglib2.view.Views;

public class MeshCursorTest
{

	@Test
	public void testCube()
	{
		// Make an image of a cube.
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );
		final FinalInterval cube = FinalInterval.createMinMax( 50, 50, 20, 90, 90, 40 );
		Views.interval( img, cube ).forEach( p -> p.set( ( byte ) expected ) );
		test( img, expected );

	}

	@Test
	public void testSmallCube()
	{
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );
		final FinalInterval cube = FinalInterval.createMinMax( 50, 50, 20, 52, 52, 22 );
		Views.interval( img, cube ).forEach( p -> p.set( ( byte ) expected ) );
		test( img, expected );
	}

	@Test
	public void testHollowCube()
	{
		// Cube with a hole inside.
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );
		final FinalInterval cube = FinalInterval.createMinMax( 50, 50, 20, 90, 90, 40 );
		Views.interval( img, cube ).forEach( p -> p.set( ( byte ) expected ) );
		final FinalInterval hole = FinalInterval.createMinMax( 60, 60, 25, 70, 70, 35 );
		Views.interval( img, hole ).forEach( p -> p.set( ( byte ) 0 ) );
		test( img, expected );
	}

	@Test
	public void testSphere()
	{
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );

		final WritableEllipsoid sphere = GeomMasks.closedEllipsoid( new double[] { 96, 96, 32 },
				new double[] { 20, 20, 20 } );
		Regions.sample( sphere, img ).forEach( p -> p.set( ( byte ) expected ) );
		test( img, expected );
	}

	@Test
	public void testHollowSphere()
	{
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );

		final WritableEllipsoid sphere = GeomMasks.closedEllipsoid( new double[] { 96, 96, 32 },
				new double[] { 20, 20, 20 } );
		Regions.sample( sphere, img ).forEach( p -> p.set( ( byte ) expected ) );
		final WritableEllipsoid hole = GeomMasks.closedEllipsoid( new double[] { 96, 96, 32 },
				new double[] { 10, 10, 10 } );
		Regions.sample( hole, img ).forEach( p -> p.set( ( byte ) 0 ) );

		test( img, expected );
	}

	@Test
	public void testEllipsoid()
	{
		final int expected = 100;
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );

		final WritableEllipsoid sphere = GeomMasks.closedEllipsoid( new double[] { 96, 96, 32 },
				new double[] { 50, 50, 10 } );
		Regions.sample( sphere, img ).forEach( p -> p.set( ( byte ) expected ) );
		test( img, expected );
	}

	@Test
	public void testExactIntegerCubeHalfOpen()
	{
		// A closed cube with flat faces exactly on pixel boundaries. The
		// half-open convention must give exactly [50,90) x [50,90) x [20,40).
		final BufferMesh mesh = exactIntegerCube( 50, 90, 20, 40 );

		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );
		final Cursor< UnsignedByteType > c = new MeshCursor<>( img.randomAccess(), mesh, new double[] { 1., 1., 1. } );
		long n = 0;
		while ( c.hasNext() )
		{
			c.fwd();
			final long x = c.getLongPosition( 0 );
			final long y = c.getLongPosition( 1 );
			final long z = c.getLongPosition( 2 );
			assertTrue( "Out of the half-open range at " + Util.printCoordinates( c ),
					x >= 50 && x < 90 && y >= 50 && y < 90 && z >= 20 && z < 40 );
			n++;
		}
		assertEquals( 40L * 40 * 20, n );
	}

	@Test
	public void testCopyCursorSharesTheIteration()
	{
		// Copies must iterate exactly the same voxels as the original.
		final BufferMesh mesh = exactIntegerCube( 50, 90, 20, 40 );
		final Img< UnsignedByteType > img = ArrayImgs.unsignedBytes( 128, 128, 64 );
		final Cursor< UnsignedByteType > c1 = new MeshCursor<>( img.randomAccess(), mesh, new double[] { 1., 1., 1. } );
		final Cursor< UnsignedByteType > c2 = c1.copy();
		long n = 0;
		while ( c2.hasNext() )
		{
			c2.fwd();
			assertTrue( "The original was exhausted before the copy, at " + Util.printCoordinates( c2 ),
					c1.hasNext() );
			c1.fwd();
			assertEquals( c1.getLongPosition( 0 ), c2.getLongPosition( 0 ) );
			assertEquals( c1.getLongPosition( 1 ), c2.getLongPosition( 1 ) );
			assertEquals( c1.getLongPosition( 2 ), c2.getLongPosition( 2 ) );
			n++;
		}
		assertEquals( 40L * 40 * 20, n );
		assertFalse( "The copy was exhausted before the original.", c1.hasNext() );
	}

	/** A closed cube with flat faces exactly on the specified pixel boundaries. */
	private static final BufferMesh exactIntegerCube( final int x0, final int x1, final int z0, final int z1 )
	{
		final NaiveDoubleMesh raw = new NaiveDoubleMesh();
		raw.vertices().add( x0, x0, z0 ); // 0
		raw.vertices().add( x1, x0, z0 ); // 1
		raw.vertices().add( x1, x1, z0 ); // 2
		raw.vertices().add( x0, x1, z0 ); // 3
		raw.vertices().add( x0, x0, z1 ); // 4
		raw.vertices().add( x1, x0, z1 ); // 5
		raw.vertices().add( x1, x1, z1 ); // 6
		raw.vertices().add( x0, x1, z1 ); // 7
		raw.triangles().add( 0, 3, 2 );
		raw.triangles().add( 0, 2, 1 );
		raw.triangles().add( 4, 5, 6 );
		raw.triangles().add( 4, 6, 7 );
		raw.triangles().add( 0, 1, 5 );
		raw.triangles().add( 0, 5, 4 );
		raw.triangles().add( 1, 2, 6 );
		raw.triangles().add( 1, 6, 5 );
		raw.triangles().add( 2, 3, 7 );
		raw.triangles().add( 2, 7, 6 );
		raw.triangles().add( 3, 0, 4 );
		raw.triangles().add( 3, 4, 7 );
		final BufferMesh mesh = new BufferMesh( 8, 12 );
		Meshes.calculateNormals( raw, mesh );
		return mesh;
	}

	private static final void test( final Img< UnsignedByteType > img, final int expected )
	{
		// Make a mask for testing where we should iterate.
		final Mask mask = Masks.toMask( RealTypeConverters.convert( img, new BitType() ) );

		// Build a mesh from the source image..
		final Mesh m = Meshes.marchingCubes( img, expected / 2. );
		final Mesh m2 = Meshes.removeDuplicateVertices( m, 2 );
		final BufferMesh mesh = new BufferMesh( m2.vertices().size(), m2.triangles().size() );
		Meshes.calculateNormals( m2, mesh );

		// Test we are iterating strictly inside the cube.
		final Cursor< UnsignedByteType > c1 = new MeshCursor<>( img.randomAccess(), mesh, new double[] { 1., 1., 1. } );
		while ( c1.hasNext() )
		{
			c1.fwd();
			assertEquals( "Unexpected pixel value at " + Util.printCoordinates( c1 ), expected, c1.get().getInteger() );
			c1.get().set( ( byte ) ( expected / 2 ) );
		}

		// Test that we iterated over all the cube.
		final IterableInterval< UnsignedByteType > region = Regions.sampleWithMask( mask, img );
		final Cursor< UnsignedByteType > c2 = region.cursor();
		while ( c2.hasNext() )
		{
			c2.fwd();
			assertEquals( "Did not iterate over pixel at " + Util.printCoordinates( c2 ), expected / 2,
					c2.get().getInteger() );
		}
	}
}
