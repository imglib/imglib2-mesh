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
package net.imglib2.mesh.view;

import java.util.Arrays;

import net.imglib2.Cursor;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.Vertex;
import net.imglib2.mesh.Vertices;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.logic.BitType;

/**
 * Benchmark the transformed mesh. Should we use a copy or a view?
 */
public class MeshTransformBenchmark
{

	public static void main( final String... args )
	{
		final int size = 256;
		final double r = 100, c = ( size - 1 ) / 2.;
		final net.imglib2.img.array.ArrayImg< BitType, ? > mask = ArrayImgs.bits( size, size, size );
		final Cursor< BitType > cur = mask.localizingCursor();
		while ( cur.hasNext() )
		{
			cur.fwd();
			final double dx = cur.getDoublePosition( 0 ) - c;
			final double dy = cur.getDoublePosition( 1 ) - c;
			final double dz = cur.getDoublePosition( 2 ) - c;
			cur.get().set( dx * dx + dy * dy + dz * dz <= r * r );
		}
		final BufferMesh deduped = Meshes.removeDuplicateVertices( Meshes.marchingCubes( mask ), 2 );
		final BufferMesh big = new BufferMesh( deduped.vertices().size(), deduped.triangles().size() );
		Meshes.calculateNormals( deduped, big );

		final int size2 = 64;
		final double r2 = 24, c2 = ( size2 - 1 ) / 2.;
		final net.imglib2.img.array.ArrayImg< BitType, ? > mask2 = ArrayImgs.bits( size2, size2, size2 );
		final Cursor< BitType > cur2 = mask2.localizingCursor();
		while ( cur2.hasNext() )
		{
			cur2.fwd();
			final double dx = cur2.getDoublePosition( 0 ) - c2;
			final double dy = cur2.getDoublePosition( 1 ) - c2;
			final double dz = cur2.getDoublePosition( 2 ) - c2;
			cur2.get().set( dx * dx + dy * dy + dz * dz <= r2 * r2 );
		}
		final BufferMesh deduped2 = Meshes.removeDuplicateVertices( Meshes.marchingCubes( mask2 ), 2 );
		final BufferMesh reasonable = new BufferMesh( deduped2.vertices().size(), deduped2.triangles().size() );
		Meshes.calculateNormals( deduped2, reasonable );

		// A generic affine: rotation around Y and Z plus a translation.
		final AffineTransform3D transform = new AffineTransform3D();
		transform.rotate( 0, Math.PI / 6. );
		transform.rotate( 2, Math.PI / 7. );
		transform.translate( 3.5, -7., 11.25 );

		System.out.println( "== big: " + big.vertices().size() + " vertices, " + big.triangles().size() + " triangles" );
		run( "big", big, transform );
		System.out.println( "== reasonable: " + reasonable.vertices().size() + " vertices, "
				+ reasonable.triangles().size() + " triangles" );
		run( "reasonable", reasonable, transform );
		System.out.println( "(sink=" + SINK + ")" );
	}

	/**
	 * Consumed so that the JIT cannot elide the measured loops. Another brain
	 * torture when benchmarking. Thanks Claude for the tip.
	 */
	private static double SINK = 0.;

	private static void run( final String name, final Mesh mesh, final AffineTransform3D transform )
	{
		// A. direct iteration.
		for ( int w = 0; w < 2; w++ )
			SINK += iterate( mesh.vertices() );
		final long[] t0 = new long[ 5 ];
		for ( int w = 0; w < 5; w++ )
		{
			final long s = System.nanoTime();
			SINK += iterate( mesh.vertices() );
			t0[ w ] = System.nanoTime() - s;
		}
		Arrays.sort( t0 );
		System.out.printf( "  %s iterate direct:      %6.2f ms%n", name, t0[ 2 ] / 1e6 );

		// B. through the view.
		final Mesh view = new TransformedMesh( mesh, transform );
		for ( int w = 0; w < 2; w++ )
			SINK += iterate( view.vertices() );
		final long[] t1 = new long[ 5 ];
		for ( int w = 0; w < 5; w++ )
		{
			final long s = System.nanoTime();
			SINK += iterate( view.vertices() );
			t1[ w ] = System.nanoTime() - s;
		}
		Arrays.sort( t1 );
		System.out.printf( "  %s iterate view:        %6.2f ms%n", name, t1[ 2 ] / 1e6 );

		// C. copy creation + iteration on the copy.
		for ( int w = 0; w < 2; w++ )
			TransformedMesh.copy( mesh, transform );
		final long[] t2 = new long[ 5 ];
		for ( int w = 0; w < 5; w++ )
		{
			final long s = System.nanoTime();
			TransformedMesh.copy( mesh, transform );
			t2[ w ] = System.nanoTime() - s;
		}
		Arrays.sort( t2 );
		final Mesh copied = TransformedMesh.copy( mesh, transform );
		for ( int w = 0; w < 2; w++ )
			SINK += iterate( copied.vertices() );
		final long[] t3 = new long[ 5 ];
		for ( int w = 0; w < 5; w++ )
		{
			final long s = System.nanoTime();
			SINK += iterate( copied.vertices() );
			t3[ w ] = System.nanoTime() - s;
		}
		Arrays.sort( t3 );
		System.out.printf( "  %s copy: create %6.2f ms, then iterate %6.2f ms%n", name, t2[ 2 ] / 1e6, t3[ 2 ] / 1e6 );
	}

	/**
	 * Iterates all vertices and sums their coordinates; the result is returned
	 * so the JIT cannot elide the loop.
	 */
	private static double iterate( final Vertices vs )
	{
		double sum = 0.;
		for ( final Vertex v : vs )
			sum += v.x() + v.y() + v.z();
		return sum;
	}
}
