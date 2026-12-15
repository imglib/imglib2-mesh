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

import java.util.Iterator;

import net.imglib2.mesh.Mesh;
import net.imglib2.mesh.Triangles;
import net.imglib2.mesh.Vertex;
import net.imglib2.mesh.Vertices;
import net.imglib2.mesh.impl.nio.BufferMesh;
import net.imglib2.realtransform.AffineTransform3D;

/**
 * Read-only view of a mesh whose vertices are mapped through an affine
 * transform.
 * <p>
 * A materialized copy with the transform applied can be obtained with
 * {@link #copy(Mesh, AffineTransform3D)}.
 * 
 * @author Jean-Yves Tinevez
 */
public class TransformedMesh implements Mesh
{

	private final TransformedVertices vertices;

	private final TransformedTriangles triangles;

	/**
	 * Creates a transformed view of the specified mesh.
	 * <p>
	 * The subsequent mesh modifications are visible in the view. The transform
	 * modifications are not.
	 * 
	 * @param in
	 *            the mesh to view.
	 * @param transform
	 *            the affine transform to apply on read.
	 */
	public TransformedMesh( final Mesh in, final AffineTransform3D transform )
	{
		this.vertices = new TransformedVertices( in.vertices(), transform );
		this.triangles = new TransformedTriangles( in.triangles(), transform );
	}

	@Override
	public Vertices vertices()
	{
		return vertices;
	}

	@Override
	public Triangles triangles()
	{
		return triangles;
	}

	/**
	 * Returns a new mesh with the transform applied to a copy of the source
	 * mesh. Positions and normals are computed in double precision then stored
	 * as floats, as everywhere in {@link BufferMesh}.
	 *
	 * @param in
	 *            the mesh to transform.
	 * @param transform
	 *            the affine transform to apply.
	 * @return a new pre-sized {@link BufferMesh}.
	 */
	public static BufferMesh copy( final Mesh in, final AffineTransform3D transform )
	{
		final double[] m = transform.getRowPackedCopy();
		final double[][] invT = inverseTranspose( m );

		final Vertices srcV = in.vertices();
		final Triangles srcT = in.triangles();
		final BufferMesh out = new BufferMesh( ( int ) srcV.size(), ( int ) srcT.sizel() );
		final double[] p = new double[ 3 ];
		final double[] nrm = new double[ 3 ];
		for ( long v = 0; v < srcV.size(); v++ )
		{
			p[ 0 ] = srcV.x( v );
			p[ 1 ] = srcV.y( v );
			p[ 2 ] = srcV.z( v );
			transform.apply( p, p );
			nrm[ 0 ] = srcV.nx( v );
			nrm[ 1 ] = srcV.ny( v );
			nrm[ 2 ] = srcV.nz( v );
			applyInverseTranspose( invT, nrm, nrm );
			out.vertices().addf( ( float ) p[ 0 ], ( float ) p[ 1 ], ( float ) p[ 2 ], ( float ) nrm[ 0 ],
					( float ) nrm[ 1 ], ( float ) nrm[ 2 ], srcV.uf( v ), srcV.vf( v ) );
		}
		final double[] n = new double[ 3 ];
		for ( long t = 0; t < srcT.sizel(); t++ )
		{
			n[ 0 ] = srcT.nx( t );
			n[ 1 ] = srcT.ny( t );
			n[ 2 ] = srcT.nz( t );
			applyInverseTranspose( invT, n, n );
			out.triangles().addf( srcT.vertex0( t ), srcT.vertex1( t ), srcT.vertex2( t ),
					( float ) n[ 0 ], ( float ) n[ 1 ], ( float ) n[ 2 ] );
		}
		return out;
	}

	/**
	 * Returns the inverse-transpose of the linear 3&times;3 part of the
	 * row-packed affine transform, the matrix that maps normal vectors. It is
	 * the identity for rigid transforms up to the rotation.
	 */
	private static double[][] inverseTranspose( final double[] m )
	{
		final double a = m[ 0 ], b = m[ 1 ], c = m[ 2 ];
		final double d = m[ 4 ], e = m[ 5 ], f = m[ 6 ];
		final double g = m[ 8 ], h = m[ 9 ], i = m[ 10 ];
		final double det = a * ( e * i - f * h ) - b * ( d * i - f * g ) + c * ( d * h - e * g );
		if ( det == 0. )
			throw new IllegalArgumentException( "The affine transform has a singular linear part." );
		final double invDet = 1. / det;
		final double[][] cof = new double[ 3 ][ 3 ];
		cof[ 0 ][ 0 ] = ( e * i - f * h ) * invDet;
		cof[ 0 ][ 1 ] = -( d * i - f * g ) * invDet;
		cof[ 0 ][ 2 ] = ( d * h - e * g ) * invDet;
		cof[ 1 ][ 0 ] = -( b * i - c * h ) * invDet;
		cof[ 1 ][ 1 ] = ( a * i - c * g ) * invDet;
		cof[ 1 ][ 2 ] = -( a * h - b * g ) * invDet;
		cof[ 2 ][ 0 ] = ( b * f - c * e ) * invDet;
		cof[ 2 ][ 1 ] = -( a * f - c * d ) * invDet;
		cof[ 2 ][ 2 ] = ( a * e - b * d ) * invDet;
		return cof;
	}

	private static void applyInverseTranspose( final double[][] m, final double[] in, final double[] out )
	{
		final double x = in[ 0 ], y = in[ 1 ], z = in[ 2 ];
		out[ 0 ] = m[ 0 ][ 0 ] * x + m[ 0 ][ 1 ] * y + m[ 0 ][ 2 ] * z;
		out[ 1 ] = m[ 1 ][ 0 ] * x + m[ 1 ][ 1 ] * y + m[ 1 ][ 2 ] * z;
		out[ 2 ] = m[ 2 ][ 0 ] * x + m[ 2 ][ 1 ] * y + m[ 2 ][ 2 ] * z;
	}

	private static final class TransformedVertices implements DelegateVertices
	{

		private final Vertices invs;

		/*
		 * Row-major 3x4 affine matrix, extracted once so that accessors do not
		 * allocate and the view stays independent of later transform changes.
		 */
		private final double m00, m01, m02, m03;

		private final double m10, m11, m12, m13;

		private final double m20, m21, m22, m23;

		// Inverse-transpose of the linear part, for normals.
		private final double n00, n01, n02;

		private final double n10, n11, n12;

		private final double n20, n21, n22;

		public TransformedVertices( final Vertices invs, final AffineTransform3D transform )
		{
			this.invs = invs;
			final double[] m = transform.getRowPackedCopy();
			m00 = m[ 0 ];
			m01 = m[ 1 ];
			m02 = m[ 2 ];
			m03 = m[ 3 ];
			m10 = m[ 4 ];
			m11 = m[ 5 ];
			m12 = m[ 6 ];
			m13 = m[ 7 ];
			m20 = m[ 8 ];
			m21 = m[ 9 ];
			m22 = m[ 10 ];
			m23 = m[ 11 ];
			final double[][] nt = inverseTranspose( m );
			n00 = nt[ 0 ][ 0 ];
			n01 = nt[ 0 ][ 1 ];
			n02 = nt[ 0 ][ 2 ];
			n10 = nt[ 1 ][ 0 ];
			n11 = nt[ 1 ][ 1 ];
			n12 = nt[ 1 ][ 2 ];
			n20 = nt[ 2 ][ 0 ];
			n21 = nt[ 2 ][ 1 ];
			n22 = nt[ 2 ][ 2 ];
		}

		@Override
		public Vertices delegate()
		{
			return invs;
		}

		@Override
		public Iterator< Vertex > iterator()
		{
			return new Iterator< Vertex >()
			{

				private long index = -1;

				private final Vertex vertex = new Vertex()
				{

					@Override
					public Mesh mesh()
					{
						return TransformedVertices.this.mesh();
					}

					@Override
					public long index()
					{
						return index;
					}

					@Override
					public double x()
					{
						return TransformedVertices.this.x( index() );
					}

					@Override
					public double y()
					{
						return TransformedVertices.this.y( index() );
					}

					@Override
					public double z()
					{
						return TransformedVertices.this.z( index() );
					}

					@Override
					public float xf()
					{
						return TransformedVertices.this.xf( index() );
					}

					@Override
					public float yf()
					{
						return TransformedVertices.this.yf( index() );
					}

					@Override
					public float zf()
					{
						return TransformedVertices.this.zf( index() );
					}
				};

				@Override
				public boolean hasNext()
				{
					return index + 1 < sizel();
				}

				@Override
				public Vertex next()
				{
					index++;
					return vertex;
				}
			};
		}

		@Override
		public double x( final long vIndex )
		{
			return m00 * invs.x( vIndex ) + m01 * invs.y( vIndex ) + m02 * invs.z( vIndex ) + m03;
		}

		@Override
		public double y( final long vIndex )
		{
			return m10 * invs.x( vIndex ) + m11 * invs.y( vIndex ) + m12 * invs.z( vIndex ) + m13;
		}

		@Override
		public double z( final long vIndex )
		{
			return m20 * invs.x( vIndex ) + m21 * invs.y( vIndex ) + m22 * invs.z( vIndex ) + m23;
		}

		@Override
		public double nx( final long vIndex )
		{
			return n00 * invs.nx( vIndex ) + n01 * invs.ny( vIndex ) + n02 * invs.nz( vIndex );
		}

		@Override
		public double ny( final long vIndex )
		{
			return n10 * invs.nx( vIndex ) + n11 * invs.ny( vIndex ) + n12 * invs.nz( vIndex );
		}

		@Override
		public double nz( final long vIndex )
		{
			return n20 * invs.nx( vIndex ) + n21 * invs.ny( vIndex ) + n22 * invs.nz( vIndex );
		}

		@Override
		public float xf( final long vIndex )
		{
			return ( float ) x( vIndex );
		}

		@Override
		public float yf( final long vIndex )
		{
			return ( float ) y( vIndex );
		}

		@Override
		public float zf( final long vIndex )
		{
			return ( float ) z( vIndex );
		}

		@Override
		public long addf( final float x, final float y, final float z, final float nx, final float ny, final float nz, final float u, final float v )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void setf( final long vIndex, final float x, final float y, final float z, final float nx, final float ny, final float nz, final float u, final float v )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void setf( final long vIndex, final float x, final float y, final float z )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void set( final long vIndex, final double x, final double y, final double z )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void set( final long vIndex, final double x, final double y, final double z, final double nx, final double ny, final double nz, final double u, final double v )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void setPositionf( final long vIndex, final float x, final float y, final float z )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}

		@Override
		public void setPosition( final long vIndex, final double x, final double y, final double z )
		{
			throw new IllegalArgumentException( "The position of mesh views are not modifiable." );
		}
	}

	private static final class TransformedTriangles implements DelegateTriangles
	{

		private final Triangles in;

		// Inverse-transpose of the linear part, for normals.
		private final double n00, n01, n02;

		private final double n10, n11, n12;

		private final double n20, n21, n22;

		public TransformedTriangles( final Triangles in, final AffineTransform3D transform )
		{
			this.in = in;
			final double[][] nt = inverseTranspose( transform.getRowPackedCopy() );
			n00 = nt[ 0 ][ 0 ];
			n01 = nt[ 0 ][ 1 ];
			n02 = nt[ 0 ][ 2 ];
			n10 = nt[ 1 ][ 0 ];
			n11 = nt[ 1 ][ 1 ];
			n12 = nt[ 1 ][ 2 ];
			n20 = nt[ 2 ][ 0 ];
			n21 = nt[ 2 ][ 1 ];
			n22 = nt[ 2 ][ 2 ];
		}

		@Override
		public Triangles delegate()
		{
			return in;
		}

		@Override
		public double nx( final long tIndex )
		{
			return n00 * in.nx( tIndex ) + n01 * in.ny( tIndex ) + n02 * in.nz( tIndex );
		}

		@Override
		public double ny( final long tIndex )
		{
			return n10 * in.nx( tIndex ) + n11 * in.ny( tIndex ) + n12 * in.nz( tIndex );
		}

		@Override
		public double nz( final long tIndex )
		{
			return n20 * in.nx( tIndex ) + n21 * in.ny( tIndex ) + n22 * in.nz( tIndex );
		}

		@Override
		public float nxf( final long tIndex )
		{
			return ( float ) nx( tIndex );
		}

		@Override
		public float nyf( final long tIndex )
		{
			return ( float ) ny( tIndex );
		}

		@Override
		public float nzf( final long tIndex )
		{
			return ( float ) nz( tIndex );
		}

		@Override
		public long addf( final long v0, final long v1, final long v2, final float nx, final float ny, final float nz )
		{
			throw new IllegalArgumentException( "The triangles of mesh views are not modifiable." );
		}
	}
}
