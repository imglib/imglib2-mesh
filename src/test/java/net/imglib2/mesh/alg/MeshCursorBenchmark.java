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

import java.util.Arrays;

import net.imglib2.Cursor;
import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.type.numeric.real.DoubleType;

/**
 * Benchmark {@link MeshCursor} on a torus.
 */
public class MeshCursorBenchmark
{

	public static void main( final String... args )
	{
		final int n = 160;
		final double R = 50.; // major radius
		final double r = 20.; // minor radius

		final double[] arr = new double[ n * n * n ];
		final double c = ( n - 1 ) / 2.;
		for ( int z = 0; z < n; z++ )
			for ( int y = 0; y < n; y++ )
				for ( int x = 0; x < n; x++ )
				{
					final double dx = x - c, dy = y - c, dz = z - c;
					final double d = Math.sqrt( dx * dx + dy * dy ) - R;
					arr[ z * n * n + y * n + x ] = r * r - d * d - dz * dz;
				}
		final long t0 = System.nanoTime();
		final BufferMesh deduped = Meshes.removeDuplicateVertices( Meshes.marchingCubes( ArrayImgs.doubles( arr, n, n, n ), 0. ), 2 );
		final BufferMesh mesh = new BufferMesh( deduped.vertices().size(), deduped.triangles().size() );
		Meshes.calculateNormals( deduped, mesh );
		System.out.println( "mesh: " + mesh.vertices().sizel() + " vertices, " + mesh.triangles().sizel()
				+ " triangles (built in " + sec( t0 ) + ")" );
		System.out.println( "bbox: " + Meshes.boundingBox( mesh ) );

		// The image to iterate over: the same scalar field, as a full Img.
		final Img< DoubleType > img = ArrayImgs.doubles( arr, n, n, n );
		final double[] cal = { 1., 1., 1. };
		final double expected = 2. * Math.PI * Math.PI * R * r * r;
		System.out.println( String.format( "analytic torus volume: %.0f (voxel = 1)", expected ) );

		final int warmup = 2;
		final int runs = 5;
		final long[] cT = new long[ runs ]; // MeshIterable construction
		final long[] bT = new long[ runs ]; // cursor() = slice all Z layers
		final long[] iT = new long[ runs ]; // full iteration
		final long[] sT = new long[ runs ]; // size()
		@SuppressWarnings( "unused" )
		long visited = -1;
		@SuppressWarnings( "unused" )
		long count = 0;
		for ( int i = 0; i < warmup + runs; i++ )
		{
			final long t1 = System.nanoTime();
			final MeshIterable< DoubleType > iter = new MeshIterable<>( img, mesh, cal );
			final long t2 = System.nanoTime();
			final Cursor< DoubleType > prepared = iter.cursor();
			final long t2b = System.nanoTime();
			// Full iteration, consuming the values so the JIT cannot elide
			// again. So expect plenty of @SuppressWarnings( "unused" )
			final Cursor< DoubleType > cursor = iter.cursor();
			double sink = 0.;
			long nVisited = 0;
			while ( cursor.hasNext() )
			{
				sink += cursor.next().getRealDouble();
				nVisited++;
			}
			final long t3 = System.nanoTime();
			@SuppressWarnings( "unused" )
			final long size = iter.size();
			final long t4 = System.nanoTime();
			count += prepared.hasNext() ? 1 : 0;
			visited = nVisited;
			if ( i >= warmup )
			{
				cT[ i - warmup ] = t2 - t1;
				bT[ i - warmup ] = t2b - t2;
				iT[ i - warmup ] = t3 - t2b;
				sT[ i - warmup ] = t4 - t3;
			}
			if ( i == warmup )
			{
				System.out.println( "visited voxels: " + nVisited + String.format( " (implied volume %.0f, vs analytic %.0f, %.1f%%)", ( double ) nVisited, expected, 100. * nVisited / expected ) );
				System.out.println( "firstElement consumed (JIT sink = " + sink + ")" );
			}
		}
		System.out.println( "MeshIterable: " + stat( cT ) );
		System.out.println( "cursor() (slices all Z layers): " + stat( bT ) );
		System.out.println( "iteration:    " + stat( iT ) );
		System.out.println( "size():       " + stat( sT ) );

		// Warm iterable: the slice map is computed once and shared by all
		// cursors and size() calls.
		final MeshIterable< DoubleType > warm = new MeshIterable<>( img, mesh, cal );
		warm.size();
		final long[] wC = new long[ runs ]; // cursor() on a warm iterable
		final long[] wI = new long[ runs ]; // full iteration, warm
		final long[] wS = new long[ runs ]; // size(), warm
		for ( int i = 0; i < warmup + runs; i++ )
		{
			final long t1 = System.nanoTime();
			final Cursor< DoubleType > cursor = warm.cursor();
			final long t2 = System.nanoTime();
			double sink = 0.;
			while ( cursor.hasNext() )
				sink += cursor.next().getRealDouble();
			final long t3 = System.nanoTime();
			final long size = warm.size();
			final long t4 = System.nanoTime();
			count += ( long ) sink + size;
			if ( i >= warmup )
			{
				wC[ i - warmup ] = t2 - t1;
				wI[ i - warmup ] = t3 - t2;
				wS[ i - warmup ] = t4 - t3;
			}
		}
		System.out.println( "warm cursor(): " + stat( wC ) );
		System.out.println( "warm iteration: " + stat( wI ) );
		System.out.println( "warm size():    " + stat( wS ) );
		if ( count == 0 )
			System.out.println( "unreachable" );
	}

	private static String stat( final long[] t )
	{
		final long[] s = t.clone();
		Arrays.sort( s );
		return String.format( "median %.1f ms, min %.1f ms", s[ s.length / 2 ] / 1e6, s[ 0 ] / 1e6 );
	}

	private static String sec( final long t0 )
	{
		return String.format( "%.1f s", ( System.nanoTime() - t0 ) / 1e9 );
	}
}
