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

import static net.imglib2.mesh.alg.zslicer.ZSlicer.EPS;
import static net.imglib2.mesh.util.MeshUtil.mround;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import gnu.trove.list.array.TDoubleArrayList;
import net.imglib2.Cursor;
import net.imglib2.RandomAccess;
import net.imglib2.RealInterval;
import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Meshes;
import net.imglib2.mesh.alg.zslicer.RamerDouglasPeucker;
import net.imglib2.mesh.alg.zslicer.Slice;
import net.imglib2.mesh.alg.zslicer.ZSlicer;

/**
 * Iterates over all the pixels of a {@link RandomAccess} that fall inside a
 * closed, two-manifold mesh. The mesh is sliced at every integer Z position
 * once, at construction; each slice is then filled scanline by scanline with a
 * ray cast along X.
 * <p>
 * A pixel is iterated if its center, projected on the slicing grid (odd
 * multiples of {@link ZSlicer#EPS} in mesh units, rounding ties up), falls
 * inside the mesh. This gives the half-open convention: pixel centers on the
 * lower side of the mesh are iterated, those on the upper side are not, on
 * every axis. Contours are simplified before filling with RDP at 1/4th of a
 * pixel, so the boundary can deviate by up to that much.
 * <p>
 * Iteration order: X fastest, then Y, then Z.
 */
public class MeshCursor< T > implements Cursor< T >
{

	private final double[] cal;

	private final int minX;

	private final int maxX;

	private final int minY;

	private final int maxY;

	private final int minZ;

	private final int maxZ;

	private final RandomAccess< T > ra;

	private final Mesh mesh;

	private final RealInterval boundingBox;

	private boolean hasNext;

	private int iy;

	private int iz;

	private int ix;

	/**
	 * List of resolved X positions where we enter / exit the mesh. Set by the
	 * ray casting algorithm.
	 */
	private final TDoubleArrayList intersectionXs = new TDoubleArrayList();

	private Slice slice;

	private final Map< Integer, Slice > sliceMap;

	/**
	 * Inclusive bounds of the current run of inside voxels, in pixel indices.
	 */
	private int runLo;

	private int runHi;

	/**
	 * Index in {@link #intersectionXs} of the first crossing of the current
	 * run.
	 */
	private int runIdx;

	public MeshCursor( final RandomAccess< T > ra, final Mesh mesh, final double[] cal )
	{
		this( ra, mesh, cal, Meshes.boundingBox( mesh ) );
	}

	public MeshCursor( final RandomAccess< T > ra, final Mesh mesh, final double[] cal, final RealInterval boundingBox )
	{
		this( ra, mesh, cal, boundingBox, buildSliceMap( mesh, boundingBox, cal[ 0 ], cal[ 2 ] ) );
	}

	/**
	 * Creates a cursor sharing a slice map built beforehand, for instance by
	 * {@link MeshIterable}. The map must have been computed from
	 * <code>mesh</code> and <code>boundingBox</code> with the same calibration.
	 */
	MeshCursor( final RandomAccess< T > ra, final Mesh mesh, final double[] cal, final RealInterval boundingBox,
			final Map< Integer, Slice > sliceMap )
	{
		this.ra = ra;
		this.mesh = mesh;
		this.boundingBox = boundingBox;
		this.cal = cal;
		final int[] b = pixelBounds( boundingBox, cal );
		this.minX = b[ 0 ];
		this.maxX = b[ 1 ];
		this.minY = b[ 2 ];
		this.maxY = b[ 3 ];
		this.minZ = b[ 4 ];
		this.maxZ = b[ 5 ];
		this.sliceMap = sliceMap;
		reset();
	}

	/**
	 * Pixel bounds of the mesh bounding box: { minX, maxX, minY, maxY, minZ,
	 * maxZ }.
	 */
	private static int[] pixelBounds( final RealInterval boundingBox, final double[] cal )
	{
		return new int[] {
				( int ) Math.floor( boundingBox.realMin( 0 ) / cal[ 0 ] ),
				( int ) Math.ceil( boundingBox.realMax( 0 ) / cal[ 0 ] ),
				( int ) Math.floor( boundingBox.realMin( 1 ) / cal[ 1 ] ),
				( int ) Math.ceil( boundingBox.realMax( 1 ) / cal[ 1 ] ),
				( int ) Math.floor( boundingBox.realMin( 2 ) / cal[ 2 ] ),
				( int ) Math.ceil( boundingBox.realMax( 2 ) / cal[ 2 ] ) };
	}

	@Override
	public void reset()
	{
		this.ix = maxX; // To force a new ray cast when we call fwd()
		this.iy = minY - 1; // Then we will move to minY.
		this.iz = minZ - 1; // Then we will move to minZ.
		this.runHi = -1; // Empty run, so that preFetch() seeks the first one.
		this.runIdx = -2;
		// Get the next z slice.
		this.hasNext = false;
		while ( true )
		{
			iz++;
			if ( iz > maxZ )
				return; // Finished!
			slice = sliceMap.get( iz );
			if ( slice != null )
				break;
		}
		preFetch();
	}

	@Override
	public void fwd()
	{
		ra.setPosition( ix, 0 );
		ra.setPosition( iy, 1 );
		ra.setPosition( iz, 2 );
		preFetch();
	}

	private void preFetch()
	{
		hasNext = false;
		while ( true )
		{
			// Still inside the current run of inside voxels?
			if ( ix < runHi )
			{
				ix++;
				hasNext = true;
				return;
			}
			// The run is exhausted: seek the next one on this line.
			if ( seekRun() )
			{
				ix = runLo;
				hasNext = true;
				return;
			}
			// No more runs on this line: next line (and slice).
			if ( !nextLine() )
				return; // Finished!
		}
	}

	/**
	 * Builds the next run of inside voxels from the crossings of the current
	 * line, starting after the run built last. Returns false when the line is
	 * exhausted.
	 */
	private boolean seekRun()
	{
		runIdx += 2;
		final int n = intersectionXs.size();
		if ( n == 1 )
		{
			// Grazing ray. Only a center projecting exactly on the crossing
			// counts as inside.
			if ( runIdx == 0 )
			{
				final double x0 = intersectionXs.getQuick( 0 );
				final int i = ( int ) Math.round( x0 / cal[ 0 ] );
				if ( i >= minX && i <= maxX && mround( i * cal[ 0 ], cal[ 0 ] * EPS, 2, 1 ) == x0 )
				{
					runLo = i;
					runHi = i;
					return true;
				}
			}
			return false;
		}
		while ( runIdx + 1 < n )
		{
			if ( buildRun( intersectionXs.getQuick( runIdx ), intersectionXs.getQuick( runIdx + 1 ) ) )
				return true;
			runIdx += 2;
		}
		return false;
	}

	/**
	 * Computes the voxel-index bounds of the inside run between two crossing
	 * positions: the first voxel has its center projected at or after
	 * <code>x0</code>, the last one strictly before <code>x1</code> (the
	 * half-open convention). Sets {@link #runLo} and {@link #runHi}, returns
	 * false when the run is empty (crossings closer than a voxel).
	 */
	private boolean buildRun( final double x0, final double x1 )
	{
		final int lo = runStart( x0, cal[ 0 ], minX, maxX );
		final int hi = runEnd( x1, cal[ 0 ], minX, maxX );
		if ( hi < lo )
			return false;
		runLo = lo;
		runHi = hi;
		return true;
	}

	/**
	 * First voxel index in <code>[minX, maxX]</code> whose projected center is
	 * at or after <code>x0</code>.
	 */
	private static int runStart( final double x0, final double xScale, final int minX, final int maxX )
	{
		int lo = Math.max( minX, ( int ) Math.ceil( x0 / xScale ) );
		while ( lo <= maxX && mround( lo * xScale, xScale * EPS, 2, 1 ) < x0 )
			lo++;
		while ( lo > minX && mround( ( lo - 1 ) * xScale, xScale * EPS, 2, 1 ) >= x0 )
			lo--;
		return lo;
	}

	/**
	 * Last voxel index in <code>[minX, maxX]</code> whose projected center is
	 * strictly before <code>x1</code>.
	 */
	private static int runEnd( final double x1, final double xScale, final int minX, final int maxX )
	{
		int hi = Math.min( maxX, ( int ) Math.floor( x1 / xScale ) );
		while ( hi >= minX && mround( hi * xScale, xScale * EPS, 2, 1 ) >= x1 )
			hi--;
		while ( hi < maxX && mround( ( hi + 1 ) * xScale, xScale * EPS, 2, 1 ) < x1 )
			hi++;
		return hi;
	}

	/**
	 * Advances to the next Y line with at least one crossing, moving to the
	 * next Z slice when Y is exhausted. Returns false when there is nothing
	 * left to iterate. Resets the run bookkeeping on success.
	 */
	private boolean nextLine()
	{
		runHi = -1;
		while ( true )
		{
			iy++;
			if ( iy > maxY )
			{
				iy = minY;

				// Get the next z slice.
				while ( true )
				{
					iz++;
					if ( iz > maxZ )
						return false; // Finished!
					slice = sliceMap.get( iz );
					if ( slice != null )
						break;
				}
			}

			// New ray cast.
			final double y = iy * cal[ 1 ];
			slice.xRayCast( y, intersectionXs, cal[ 1 ] );

			// No intersection on this line, move to the next.
			if ( !intersectionXs.isEmpty() )
			{
				runIdx = -2;
				return true;
			}
		}
	}

	@Override
	public boolean hasNext()
	{
		return hasNext;
	}

	@Override
	public void jumpFwd( final long steps )
	{
		for ( int i = 0; i < steps; i++ )
			fwd();
	}

	@Override
	public T next()
	{
		fwd();
		return get();
	}

	@Override
	public long getLongPosition( final int d )
	{
		return ra.getLongPosition( d );
	}

	/**
	 * Copies the cursor, sharing the slice map and the mesh: iterating a copy
	 * yields exactly the same voxels as the original, whatever happened to the
	 * mesh since. This makes copies cheap, as required for parallel iteration.
	 */
	@Override
	public Cursor< T > copyCursor()
	{
		return new MeshCursor<>( ra.copy(), mesh, cal.clone(), boundingBox, sliceMap );
	}

	@Override
	public Cursor< T > copy()
	{
		return copyCursor();
	}

	@Override
	public int numDimensions()
	{
		return 3;
	}

	@Override
	public T get()
	{
		return ra.get();
	}

	/**
	 * Computes the intersections of the specified mesh with the multiple
	 * Z-slice <b>at integer coordinates</b> corresponding to 1-pixel spacing in
	 * Z. This is why we need to have the <code>calibration</code> array.
	 *
	 * @param mesh
	 *            the mesh to reslice.
	 * @param boundingBox
	 *            its bounding box.
	 * @param calibration
	 *            the pixel size array, needed to compute the 1-pixel spacing.
	 * @return a map from slice position (integer, pixel coordinates) to slices.
	 */
	static final Map< Integer, Slice > buildSliceMap( final Mesh mesh, final RealInterval boundingBox,
			final double xyScale, final double zScale )
	{
		final int minZ = ( int ) Math.ceil( boundingBox.realMin( 2 ) / zScale );
		final int maxZ = ( int ) Math.floor( boundingBox.realMax( 2 ) / zScale );
		/*
		 * Compute the Z integers, in pixel coordinates, of the mesh
		 * intersection. These coordinates are absolute value (relative to mesh
		 * center).
		 */
		final int[] zSlices = new int[ maxZ - minZ + 1 ];
		/*
		 * Compute equivalent Z positions in mesh units, of these intersections.
		 */
		final double[] zPos = new double[ zSlices.length ];
		for ( int i = 0; i < zSlices.length; i++ )
		{
			zSlices[ i ] = ( minZ + i );// pixel coords, absolute value
			zPos[ i ] = zSlices[ i ] * zScale;
		}

		// Compute the slices.
		final List< Slice > slices = ZSlicer.slices( mesh, zPos, zScale );

		// Simplify below 1/4th of a pixel.
		final double epsilon = xyScale * 0.25;
		final List< Slice > simplifiedSlices = slices.stream().map( s -> RamerDouglasPeucker.simplify( s, epsilon ) )
				.collect( Collectors.toList() );

		// Store in a map of Z slice -> slice.
		final Map< Integer, Slice > sliceMap = new HashMap<>();
		for ( int i = 0; i < zSlices.length; i++ )
			sliceMap.put( Integer.valueOf( zSlices[ i ] ), simplifiedSlices.get( i ) );

		return sliceMap;
	}

	/**
	 * Counts the voxels {@link #MeshCursor(RandomAccess, Mesh, double[])} would
	 * iterate over, without accessing any pixel: the same slicing and fill, but
	 * only summing the runs.
	 */
	static long countVoxels( final Map< Integer, Slice > sliceMap, final double[] cal, final RealInterval boundingBox )
	{
		final int[] b = pixelBounds( boundingBox, cal );
		final TDoubleArrayList xs = new TDoubleArrayList();
		long count = 0;
		for ( final Slice slice : sliceMap.values() )
		{
			for ( int y = b[ 2 ]; y <= b[ 3 ]; y++ )
			{
				slice.xRayCast( y * cal[ 1 ], xs, cal[ 1 ] );
				final int n = xs.size();
				if ( n == 1 )
				{
					// Grazing ray: only a center projecting exactly on the
					// crossing counts as inside.
					final double x0 = xs.getQuick( 0 );
					final int i = ( int ) Math.round( x0 / cal[ 0 ] );
					if ( i >= b[ 0 ] && i <= b[ 1 ] && mround( i * cal[ 0 ], cal[ 0 ] * EPS, 2, 1 ) == x0 )
						count++;
					continue;
				}
				for ( int i = 0; i + 1 < n; i += 2 )
				{
					final int lo = runStart( xs.getQuick( i ), cal[ 0 ], b[ 0 ], b[ 1 ] );
					final int hi = runEnd( xs.getQuick( i + 1 ), cal[ 0 ], b[ 0 ], b[ 1 ] );
					if ( hi >= lo )
						count += hi - lo + 1;
				}
			}
		}
		return count;
	}
}
