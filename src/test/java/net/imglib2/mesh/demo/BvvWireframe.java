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
package net.imglib2.mesh.demo;

import java.awt.Color;
import java.nio.FloatBuffer;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL3;

import bvv.core.backend.jogl.JoglGpuContext;
import bvv.core.shadergen.DefaultShader;
import bvv.core.shadergen.Shader;
import bvv.core.shadergen.generate.Segment;
import bvv.core.shadergen.generate.SegmentTemplate;
import net.imglib2.mesh.Mesh;

/**
 * Draws the visible wireframe of a mesh in a BVV window: one GL_LINES
 * primitive per triangle edge, with the edges of back-facing triangles
 * clipped away in the vertex shader. Each edge is emitted once per adjacent
 * triangle, so an edge is drawn when at least one of its two triangles faces
 * the camera.
 */
public class BvvWireframe
{

	private final Shader prog;

	private final Color color;

	private boolean initialized;

	private final int[] vao = new int[ 1 ];

	private final int[] vbo = new int[ 1 ];

	private int nVertices;

	private FloatBuffer data;

	public BvvWireframe( final Mesh mesh, final Color color )
	{
		this.color = color;
		final Segment vp = new SegmentTemplate( BvvWireframe.class, "edges.vp" ).instantiate();
		final Segment fp = new SegmentTemplate( BvvWireframe.class, "lines.fp" ).instantiate();
		prog = new DefaultShader( vp.getCode(), fp.getCode() );

		/*
		 * One edge per side of each triangle; each vertex carries the triangle
		 * face normal, computed here from the winding.
		 */
		final int nT = mesh.triangles().size();
		data = FloatBuffer.allocate( 6 * 6 * nT );
		for ( int t = 0; t < nT; t++ )
		{
			final int v0 = ( int ) mesh.triangles().vertex0( t );
			final int v1 = ( int ) mesh.triangles().vertex1( t );
			final int v2 = ( int ) mesh.triangles().vertex2( t );
			final double x0 = mesh.vertices().xf( v0 );
			final double y0 = mesh.vertices().yf( v0 );
			final double z0 = mesh.vertices().zf( v0 );
			final double x1 = mesh.vertices().xf( v1 );
			final double y1 = mesh.vertices().yf( v1 );
			final double z1 = mesh.vertices().zf( v1 );
			final double x2 = mesh.vertices().xf( v2 );
			final double y2 = mesh.vertices().yf( v2 );
			final double z2 = mesh.vertices().zf( v2 );
			double nx = ( y1 - y0 ) * ( z2 - z0 ) - ( z1 - z0 ) * ( y2 - y0 );
			double ny = ( z1 - z0 ) * ( x2 - x0 ) - ( x1 - x0 ) * ( z2 - z0 );
			double nz = ( x1 - x0 ) * ( y2 - y0 ) - ( y1 - y0 ) * ( x2 - x0 );
			final double m = Math.sqrt( nx * nx + ny * ny + nz * nz );
			if ( m > 1e-12 )
			{
				nx /= m;
				ny /= m;
				nz /= m;
			}
			else
			{
				nx = 0.;
				ny = 0.;
				nz = 0.;
			}
			push( data, x0, y0, z0, nx, ny, nz );
			push( data, x1, y1, z1, nx, ny, nz );
			push( data, x1, y1, z1, nx, ny, nz );
			push( data, x2, y2, z2, nx, ny, nz );
			push( data, x2, y2, z2, nx, ny, nz );
			push( data, x0, y0, z0, nx, ny, nz );
		}
		data.flip();
		nVertices = 6 * nT;
	}

	private static void push( final FloatBuffer data, final double x, final double y, final double z,
			final double nx, final double ny, final double nz )
	{
		data.put( ( float ) x ).put( ( float ) y ).put( ( float ) z );
		data.put( ( float ) nx ).put( ( float ) ny ).put( ( float ) nz );
	}

	private void init( final GL3 gl )
	{
		initialized = true;
		gl.glGenVertexArrays( 1, vao, 0 );
		gl.glGenBuffers( 1, vbo, 0 );
		gl.glBindBuffer( GL.GL_ARRAY_BUFFER, vbo[ 0 ] );
		gl.glBufferData( GL.GL_ARRAY_BUFFER, data.limit() * Float.BYTES, data, GL.GL_STATIC_DRAW );
		gl.glBindVertexArray( vao[ 0 ] );
		gl.glBindBuffer( GL.GL_ARRAY_BUFFER, vbo[ 0 ] );
		gl.glVertexAttribPointer( 0, 3, GL.GL_FLOAT, false, 6 * Float.BYTES, 0 );
		gl.glVertexAttribPointer( 1, 3, GL.GL_FLOAT, false, 6 * Float.BYTES, 3 * Float.BYTES );
		gl.glEnableVertexAttribArray( 0 );
		gl.glEnableVertexAttribArray( 1 );
		gl.glBindVertexArray( 0 );
		gl.glBindBuffer( GL.GL_ARRAY_BUFFER, 0 );
	}

	public void draw( final GL3 gl, final Matrix4fc pvm, final Matrix4fc vm )
	{
		if ( !initialized )
			init( gl );

		final JoglGpuContext context = JoglGpuContext.get( gl );
		final Matrix4f itvm = new Matrix4f( vm ).invert().transpose();
		prog.getUniformMatrix4f( "pvm" ).set( pvm );
		prog.getUniformMatrix4f( "vm" ).set( vm );
		prog.getUniformMatrix3f( "itvm" ).set( itvm.get3x3( new Matrix3f() ) );
		prog.getUniform4f( "LineColor" ).set(
				color.getRed() / 255f,
				color.getGreen() / 255f,
				color.getBlue() / 255f,
				1f );
		prog.setUniforms( context );
		prog.use( context );
		gl.glBindVertexArray( vao[ 0 ] );
		gl.glDrawArrays( GL.GL_LINES, 0, nVertices );
		gl.glBindVertexArray( 0 );
	}
}
