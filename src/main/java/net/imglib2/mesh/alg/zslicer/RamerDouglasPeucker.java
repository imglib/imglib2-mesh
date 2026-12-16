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

import java.util.ArrayList;
import java.util.List;

public class RamerDouglasPeucker
{

	/**
	 * Applies the Ramer-Douglas-Peucker algorithm to the contours of a slice.
	 */
	public static final Slice simplify( final Slice slice, final double epsilon )
	{

		final List< Contour > simplifiedSlice = new ArrayList<>( slice.size() );
		for ( final Contour contour : slice )
		{
			final Contour merged = mergeClose( contour, epsilon );
			final Contour out = new Contour( contour.isInterior() );
			douglasPeucker( merged, 0, merged.size(), epsilon, out );
			simplifiedSlice.add( out );
		}
		return new Slice( simplifiedSlice, slice.z() );
	}

	/**
	 * Prunes consecutive points closer than <code>epsilon</code> from a
	 * contour.
	 */
	private static final Contour mergeClose( final Contour in, final double epsilon )
	{
		final Contour out = new Contour( in.isInterior() );
		boolean first = true;
		double lx = 0.;
		double ly = 0.;
		for ( int i = 0; i < in.size(); i++ )
		{
			final double x = in.x( i );
			final double y = in.y( i );
			final double dx = x - lx;
			final double dy = y - ly;
			if ( first || dx * dx + dy * dy > epsilon * epsilon )
			{
				out.add( x, y, in.nx( i ), in.ny( i ) );
				lx = x;
				ly = y;
				first = false;
			}
		}
		return out;
	}

	/**
	 * Given a contour, build a similar contour with fewer points.
	 * <p>
	 * The Ramer–Douglas–Peucker algorithm (RDP) is an algorithm for reducing
	 * the number of points in a curve that is approximated by a series of
	 * points.
	 * <p>
	 *
	 * @see <a href=
	 *      "https://en.wikipedia.org/wiki/Ramer%E2%80%93Douglas%E2%80%93Peucker_algorithm">Ramer–Douglas–Peucker
	 *      Algorithm (Wikipedia)</a>
	 * @author Justin Wetherell
	 *
	 * @param in
	 *            the contour to simplify.
	 * @param epsilon
	 *            distance threshold.
	 * @return a new simplified contour.
	 */
	public static final Contour simplify( final Contour in, final double epsilon )
	{
		final Contour out = new Contour( in.isInterior() );
		douglasPeucker( in, 0, in.size(), epsilon, out );
		return out;
	}

	private static final void douglasPeucker( final Contour in, final int s, final int e, final double epsilon,
			final Contour out )
	{
		// Find the point with the maximum distance
		double dmax = 0;
		int index = 0;

		final int start = s;
		final int end = e - 1;
		for ( int i = start + 1; i < end; i++ )
		{
			// Point
			final double px = in.x( i );
			final double py = in.y( i );
			// Start
			final double vx = in.x( start );
			final double vy = in.y( start );
			// End
			final double wx = in.x( end );
			final double wy = in.y( end );
			final double d = perpendicularDistance( px, py, vx, vy, wx, wy );
			if ( d > dmax )
			{
				index = i;
				dmax = d;
			}
		}
		// If max distance is greater than epsilon, recursively simplify
		if ( dmax > epsilon )
		{
			// Recursive call
			douglasPeucker( in, s, index, epsilon, out );
			douglasPeucker( in, index, e, epsilon, out );
		}
		else
		{
			out.add( in.x( start ), in.y( start ), in.nx( start ), in.ny( start ) );
			if ( end > start )
				out.add( in.x( end ), in.y( end ), in.nx( end ), in.ny( end ) );
		}
	}

	private static final double perpendicularDistance( final double px, final double py, final double vx,
			final double vy, final double wx, final double wy )
	{
		return Math.sqrt( distanceToSegmentSquared( px, py, vx, vy, wx, wy ) );
	}

	private static final double distanceToSegmentSquared( final double px, final double py, final double vx,
			final double vy, final double wx, final double wy )
	{
		final double l2 = distanceSquaredBetweenPoints( vx, vy, wx, wy );
		if ( l2 == 0 )
			return distanceSquaredBetweenPoints( px, py, vx, vy );
		final double t = ( ( px - vx ) * ( wx - vx ) + ( py - vy ) * ( wy - vy ) ) / l2;
		if ( t < 0 )
			return distanceSquaredBetweenPoints( px, py, vx, vy );
		if ( t > 1 )
			return distanceSquaredBetweenPoints( px, py, wx, wy );
		return distanceSquaredBetweenPoints( px, py, ( vx + t * ( wx - vx ) ), ( vy + t * ( wy - vy ) ) );
	}

	private static final double distanceSquaredBetweenPoints( final double vx, final double vy, final double wx,
			final double wy )
	{
		final double deltax = ( vx - wx );
		final double deltay = ( vy - wy );
		return deltax * deltax + deltay * deltay;
	}
}
