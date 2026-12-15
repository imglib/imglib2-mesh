package net.imglib2.mesh.alg.zslicer;

import java.util.Arrays;
import java.util.List;

import net.imglib2.Cursor;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.type.logic.BitType;

/**
 * Times {@link ZSlicer} on spheres of three sizes, to track slicing
 * performance.
 */
public class ZSlicerBenchmark
{

	public static void main( final String... args )
	{
		bench( "reasonable", 64, 24 );
		bench( "big", 256, 100 );
		// 8.3M triangles. Needs -Xmx8g and ~20 s to create the mesh.
//		bench( "xl", 1288, 632 );
	}

	private static void bench( final String name, final int size, final double radius )
	{
		System.out.println( "== " + name + ": sphere " + size + "^3, r=" + radius );
		final long t0 = System.nanoTime();
		final Mesh mesh = sphere( size, radius );
		System.out.println( "mesh: " + mesh.vertices().sizel() + " vertices, "
				+ mesh.triangles().sizel() + " triangles (built in " + sec( t0 ) + ")" );

		final double c = ( size - 1 ) / 2.;
		final int nPlanes = 21;
		final double[] zs = new double[ nPlanes ];
		for ( int i = 0; i < nPlanes; i++ )
			zs[ i ] = ( c - radius * 0.6 ) + ( radius * 1.2 ) * i / ( nPlanes - 1. );

		int count = 0;
		for ( int r = 0; r < 2; r++ ) // warmup
			count += slices( mesh, zs );

		final int runs = 5;
		final long[] times = new long[ runs ];
		for ( int r = 0; r < runs; r++ )
		{
			final long t = System.nanoTime();
			count += slices( mesh, zs );
			times[ r ] = System.nanoTime() - t;
		}
		Arrays.sort( times );
		System.out.println( "slices() over " + nPlanes + " planes: median "
				+ ms( times[ runs / 2 ] ) + ", min " + ms( times[ 0 ] )
				+ "  (contour count = " + count + ")" );
	}

	private static int slices( final Mesh mesh, final double[] zs )
	{
		final List< Slice > slices = ZSlicer.slices( mesh, zs, 1.0 );
		int n = 0;
		for ( final Slice s : slices )
			n += s.size();
		return n; // consumed so the JIT cannot eliminate the call
	}

	private static Mesh sphere( final int size, final double radius )
	{
		final net.imglib2.img.array.ArrayImg< BitType, ? > mask = ArrayImgs.bits( size, size, size );
		final double c = ( size - 1 ) / 2.;
		final Cursor< BitType > cursor = mask.localizingCursor();
		while ( cursor.hasNext() )
		{
			cursor.fwd();
			final double dx = cursor.getDoublePosition( 0 ) - c;
			final double dy = cursor.getDoublePosition( 1 ) - c;
			final double dz = cursor.getDoublePosition( 2 ) - c;
			cursor.get().set( dx * dx + dy * dy + dz * dz <= radius * radius );
		}
		return finalized( Meshes.marchingCubes( mask ) );
	}

	private static Mesh finalized( final Mesh raw )
	{
		final BufferMesh deduped = Meshes.removeDuplicateVertices( raw, 2 );
		final BufferMesh mesh = new BufferMesh( deduped.vertices().size(), deduped.triangles().size() );
		Meshes.calculateNormals( deduped, mesh );
		return mesh;
	}

	private static String ms( final long ns )
	{
		return String.format( "%.0f ms", ns / 1e6 );
	}

	private static String sec( final long t0 )
	{
		return String.format( "%.1f s", ( System.nanoTime() - t0 ) / 1e9 );
	}
}
