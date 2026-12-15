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
import java.util.List;

import org.joml.Matrix4fc;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL3;

import bvv.core.backend.jogl.JoglGpuContext;
import bvv.core.shadergen.DefaultShader;
import bvv.core.shadergen.Shader;
import bvv.core.shadergen.generate.Segment;
import bvv.core.shadergen.generate.SegmentTemplate;

/**
 * Draws closed polylines in a BVV window as screen-space fat lines of constant
 * pixel width, one draw call per polyline, each with its own color.
 *
 * Core-profile OpenGL does not honor <code>glLineWidth</code> &gt; 1, so each
 * segment is emitted as a quad expanded in the vertex shader along the
 * screen-space normal of its projection. Adapted from the TrackMate BVV mesh
 * view.
 */
public class BvvLines
{

	private static final int FLOATS_PER_VERTEX = 8; // pos(3) dir(3) corner(2)

	private final Shader prog;

	/*
	 * Written on the AWT thread by update(), read on the GL thread by
	 * draw(). The volatile version field provides the happens-before edge:
	 * draw() sees a new version only after the new data was published.
	 */
	private volatile List< float[] > loops;

	private volatile Color[] colors;

	private volatile long version = 0;

	private long uploaded = -1;

	private float width = 3f;

	private int[] vaos;

	private int[] vbos;

	private int[] nVertices = new int[ 1 ]; // 6 per segment

	private final boolean depthTest;

	public BvvLines( final List< float[] > loops, final List< Color > colors )
	{
		this( loops, colors, false );
	}

	public BvvLines( final List< float[] > loops, final List< Color > colors, final boolean depthTest )
	{
		if ( loops.size() != colors.size() )
			throw new IllegalArgumentException( "Loops and colors must have the same size." );
		this.loops = loops;
		this.colors = colors.toArray( new Color[ 0 ] );
		this.nVertices = new int[ Math.max( 1, loops.size() ) ];
		this.depthTest = depthTest;
		for ( int i = 0; i < loops.size(); i++ )
			nVertices[ i ] = 6 * ( loops.get( i ).length / 3 );
		final Segment vp = new SegmentTemplate( BvvLines.class, "lines.vp" ).instantiate();
		final Segment fp = new SegmentTemplate( BvvLines.class, "lines.fp" ).instantiate();
		prog = new DefaultShader( vp.getCode(), fp.getCode() );
	}

	/**
	 * Replaces the polylines and their colors. Must not be called from the
	 * GL thread: it only builds the new buffers and bumps a version counter;
	 * the re-upload happens at the next draw.
	 *
	 * @param loops
	 *            the new polylines, one {@code xyz xyz ...} array per loop.
	 * @param colors
	 *            the new colors, one per loop.
	 */
	public void update( final List< float[] > loops, final List< Color > colors )
	{
		if ( loops.size() != colors.size() )
			throw new IllegalArgumentException( "Loops and colors must have the same size." );
		this.loops = loops;
		this.colors = colors.toArray( new Color[ 0 ] );
		this.nVertices = new int[ Math.max( 1, loops.size() ) ];
		for ( int i = 0; i < loops.size(); i++ )
			nVertices[ i ] = 6 * ( loops.get( i ).length / 3 );
		version++;
	}

	/**
	 * Sets the line width in pixels of the render target.
	 *
	 * @param width
	 *            the width, in pixels. Default 3.
	 */
	public void setWidth( final float width )
	{
		this.width = width;
	}

	private void init( final GL3 gl )
	{
		uploaded = version;
		final int n = loops.size();
		if ( vaos != null )
		{
			gl.glDeleteVertexArrays( vaos.length, vaos, 0 );
			gl.glDeleteBuffers( vbos.length, vbos, 0 );
		}
		vaos = new int[ n ];
		vbos = new int[ n ];
		gl.glGenVertexArrays( n, vaos, 0 );
		gl.glGenBuffers( n, vbos, 0 );
		for ( int i = 0; i < n; i++ )
		{
			final FloatBuffer data = buildQuadMesh( loops.get( i ) );
			gl.glBindBuffer( GL.GL_ARRAY_BUFFER, vbos[ i ] );
			gl.glBufferData( GL.GL_ARRAY_BUFFER, data.limit() * Float.BYTES, data, GL.GL_STATIC_DRAW );
			gl.glBindVertexArray( vaos[ i ] );
			gl.glBindBuffer( GL.GL_ARRAY_BUFFER, vbos[ i ] );
			gl.glVertexAttribPointer( 0, 3, GL.GL_FLOAT, false, FLOATS_PER_VERTEX * Float.BYTES, 0 );
			gl.glVertexAttribPointer( 1, 3, GL.GL_FLOAT, false, FLOATS_PER_VERTEX * Float.BYTES, 3 * Float.BYTES );
			gl.glVertexAttribPointer( 2, 2, GL.GL_FLOAT, false, FLOATS_PER_VERTEX * Float.BYTES, 6 * Float.BYTES );
			gl.glEnableVertexAttribArray( 0 );
			gl.glEnableVertexAttribArray( 1 );
			gl.glEnableVertexAttribArray( 2 );
			gl.glBindVertexArray( 0 );
			gl.glBindBuffer( GL.GL_ARRAY_BUFFER, 0 );
		}
	}

	private static FloatBuffer buildQuadMesh( final float[] src )
	{
		final int nP = src.length / 3;
		final FloatBuffer data = FloatBuffer.allocate( 6 * nP * FLOATS_PER_VERTEX );
		for ( int k = 0; k < nP; k++ )
		{
			final int k2 = ( k + 1 ) % nP;
			final float x0 = src[ 3 * k ];
			final float y0 = src[ 3 * k + 1 ];
			final float z0 = src[ 3 * k + 2 ];
			final float x1 = src[ 3 * k2 ];
			final float y1 = src[ 3 * k2 + 1 ];
			final float z1 = src[ 3 * k2 + 2 ];
			final float dx = x1 - x0;
			final float dy = y1 - y0;
			final float dz = z1 - z0;
			push( data, x0, y0, z0, dx, dy, dz, -1, 0 );
			push( data, x0, y0, z0, dx, dy, dz, +1, 0 );
			push( data, x1, y1, z1, dx, dy, dz, -1, 1 );
			push( data, x1, y1, z1, dx, dy, dz, -1, 1 );
			push( data, x0, y0, z0, dx, dy, dz, +1, 0 );
			push( data, x1, y1, z1, dx, dy, dz, +1, 1 );
		}
		data.flip();
		return data;
	}

	private static void push( final FloatBuffer data, final float x, final float y, final float z,
			final float dx, final float dy, final float dz, final float side, final float end )
	{
		data.put( x ).put( y ).put( z );
		data.put( dx ).put( dy ).put( dz );
		data.put( side ).put( end );
	}

	public void draw( final GL3 gl, final Matrix4fc pvm, final float rw, final float rh )
	{
		if ( uploaded != version )
			init( gl );

		final JoglGpuContext context = JoglGpuContext.get( gl );
		prog.getUniformMatrix4f( "pvm" ).set( pvm );
		prog.getUniform1f( "Width" ).set( width );
		prog.getUniform1f( "RW" ).set( rw );
		prog.getUniform1f( "RH" ).set( rh );

		/*
		 * The quad mesh contains triangles of both windings; culling must not
		 * drop half of them.
		 */
		gl.glDisable( GL.GL_CULL_FACE );

		if ( !depthTest )
			gl.glDisable( GL.GL_DEPTH_TEST );
		for ( int i = 0; i < vaos.length; i++ )
		{
			final Color c = colors[ i ];
			prog.getUniform4f( "LineColor" ).set(
					c.getRed() / 255f,
					c.getGreen() / 255f,
					c.getBlue() / 255f,
					1f );
			prog.setUniforms( context );
			prog.use( context );
			gl.glBindVertexArray( vaos[ i ] );
			gl.glDrawArrays( GL.GL_TRIANGLES, 0, nVertices[ i ] );
		}
		gl.glBindVertexArray( 0 );
		if ( !depthTest )
			gl.glEnable( GL.GL_DEPTH_TEST );
		gl.glEnable( GL.GL_CULL_FACE );
	}
}
