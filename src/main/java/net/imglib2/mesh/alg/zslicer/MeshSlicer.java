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

import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.view.TransformedMesh;
import net.imglib2.realtransform.AffineTransform3D;

/**
 * Slice a mesh by an arbitrarily oriented plane. This is a front-end to
 * {@link ZSlicer}: the mesh is viewed in a frame where the plane is horizontal,
 * sliced by the Z-slicer, and the contours come back in the plane coordinates.
 * The plane is specified by a unit normal and the planes are given as signed
 * distances along it: the plane of height <code>z</code> is the set of points
 * <code>p</code> with <code>p&middot;n = z</code>.
 * <p>
 * The returned {@link Section}s report their contours in the world frame of the
 * mesh; the plane-frame slice remains reachable via {@link Section#slice()}.
 * {@link Slice#z()} reports the height snapped to an odd multiple of
 * <code>eps</code>, like in the {@link ZSlicer}.
 * <p>
 * Mesh requirements and limits are those of {@link ZSlicer}: the mesh must be
 * two-manifold.
 *
 * @author Jean-Yves Tinevez
 */
public class MeshSlicer
{

	/**
	 * Slice a mesh by a plane of the specified orientation and height.
	 *
	 * @param mesh
	 *            the mesh to slice. Not modified.
	 * @param normal
	 *            the normal of the plane. Does not have to be normalized; it is
	 *            normalized to unit length by this call.
	 * @param scale
	 *            some length scale (such as the pixel size), used to shift the
	 *            vertices and plane height by a small fraction of this size.
	 * @param z
	 *            the signed distance along the normal of the plane to slice
	 *            through.
	 * @return the section of the mesh at the specified plane.
	 */
	public static Section slice( final Mesh mesh, final double[] normal, final double scale, final double z )
	{
		return slices( mesh, normal, scale, new double[] { z } ).get( 0 );
	}

	/**
	 * Slice a mesh by several planes of the same orientation, given as signed
	 * distances along the unit normal.
	 *
	 * @param mesh
	 *            the mesh to slice. Not modified.
	 * @param normal
	 *            the normal of the planes. Does not have to be normalized; it
	 *            is normalized to unit length by this call.
	 * @param scale
	 *            some length scale (such as the pixel size), used to shift the
	 *            vertices and plane heights by a small fraction of this size.
	 * @param zs
	 *            the signed distances along the normal of the planes to slice
	 *            through.
	 * @return a new list of {@link Section}s, one per requested plane, with
	 *         contours in the world coordinates of the mesh.
	 */
	public static List< Section > slices( final Mesh mesh, final double[] normal, final double scale, final double... zs )
	{
		// Normalize the plane normal.
		final double norm = Math.sqrt(
				normal[ 0 ] * normal[ 0 ]
						+ normal[ 1 ] * normal[ 1 ]
						+ normal[ 2 ] * normal[ 2 ] );
		if ( norm == 0. )
			throw new IllegalArgumentException( "The plane normal is the zero vector." );
		final double nx = normal[ 0 ] / norm;
		final double ny = normal[ 1 ] / norm;
		final double nz = normal[ 2 ] / norm;

		final double ax = Math.abs( nx );
		final double ay = Math.abs( ny );
		final double az = Math.abs( nz );
		double ux, uy, uz;
		if ( ax <= ay && ax <= az )
		{
			ux = 1. - nx * nx; // a = ( 1, 0, 0 ), u = a - ( a . n ) n
			uy = 0. - ny * nx;
			uz = 0. - nz * nx;
		}
		else if ( ay <= az )
		{
			ux = 0. - nx * ny; // a = ( 0, 1, 0 )
			uy = 1. - ny * ny;
			uz = 0. - nz * ny;
		}
		else
		{
			ux = 0. - nx * nz; // a = ( 0, 0, 1 )
			uy = 0. - ny * nz;
			uz = 1. - nz * nz;
		}
		final double un = Math.sqrt( ux * ux + uy * uy + uz * uz );
		ux /= un;
		uy /= un;
		uz /= un;
		final double vx = ny * uz - nz * uy; // v = n x u
		final double vy = nz * ux - nx * uz;
		final double vz = nx * uy - ny * ux;

		/*
		 * View the mesh in the plane frame. Face normals rotate the same way
		 * (they are proper vectors), which preserves the outward orientation
		 * the Z-slicer relies on.
		 */
		final AffineTransform3D toPlane = new AffineTransform3D();
		toPlane.set( ux, uy, uz, 0., vx, vy, vz, 0., nx, ny, nz, 0. );
		final Mesh rotated = new TransformedMesh( mesh, toPlane );

		final double[] frame = { ux, uy, uz, vx, vy, vz, nx, ny, nz };
		final List< Section > sections = new ArrayList<>( zs.length );
		for ( final Slice slice : ZSlicer.slices( rotated, zs, scale ) )
			sections.add( new Section( slice, frame ) );
		return sections;
	}
}
