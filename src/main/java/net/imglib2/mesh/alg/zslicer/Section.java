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
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/**
 * The section of a mesh by an arbitrarily oriented plane, reporting its
 * contours in the world frame of the mesh. It wraps the {@link Slice}
 * computed in the plane frame by {@link MeshSlicer} and maps contour points
 * back to the world frame on demand; nothing is copied or recomputed.
 * <p>
 * The contours are sorted by decreasing area, as in a {@link Slice}.
 *
 * @author Jean-Yves Tinevez
 */
public final class Section implements Collection< Contour3D >
{

	private final Slice slice;

	private final List< Contour3D > contours;

	private final double z;

	Section( final Slice slice, final double[] frame )
	{
		this.slice = slice;
		this.z = slice.z();
		this.contours = new ArrayList<>( slice.size() );
		for ( final Contour c : slice )
			contours.add( new Contour3D( c, frame, z ) );
	}

	/**
	 * Returns the signed distance along the plane normal at which this section
	 * was computed.
	 *
	 * @return the plane height of this section.
	 */
	public double z()
	{
		return z;
	}

	/**
	 * Returns the underlying XY slice.
	 *
	 * @return the plane-frame slice backing this section.
	 */
	public Slice slice()
	{
		return slice;
	}

	@Override
	public int size()
	{
		return contours.size();
	}

	@Override
	public boolean isEmpty()
	{
		return contours.isEmpty();
	}

	@Override
	public boolean contains( final Object o )
	{
		return contours.contains( o );
	}

	@Override
	public Iterator< Contour3D > iterator()
	{
		return contours.iterator();
	}

	@Override
	public Object[] toArray()
	{
		return contours.toArray();
	}

	@Override
	public < T > T[] toArray( final T[] a )
	{
		return contours.toArray( a );
	}

	@Override
	public boolean add( final Contour3D e )
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}

	@Override
	public boolean remove( final Object o )
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}

	@Override
	public boolean containsAll( final Collection< ? > c )
	{
		return contours.containsAll( c );
	}

	@Override
	public boolean addAll( final Collection< ? extends Contour3D > c )
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}

	@Override
	public boolean removeAll( final Collection< ? > c )
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}

	@Override
	public boolean retainAll( final Collection< ? > c )
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}

	@Override
	public void clear()
	{
		throw new UnsupportedOperationException( "Section class is unmodifiable." );
	}
}
