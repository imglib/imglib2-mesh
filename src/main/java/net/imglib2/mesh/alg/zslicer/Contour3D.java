package net.imglib2.mesh.alg.zslicer;

/**
 * A closed contour of a mesh section, with its points reported in the world
 * frame of the mesh. It's basically a {@link Contour} with normal and plane
 * orientation information used to compute the world coordinates.
 * 
 * @author Jean-Yves Tinevez
 */
public final class Contour3D
{

	private final Contour contour;

	private final double ux, uy, uz;

	private final double vx, vy, vz;

	private final double nx, ny, nz;

	private final double z;

	Contour3D( final Contour contour, final double[] frame, final double z )
	{
		this.contour = contour;
		this.ux = frame[ 0 ];
		this.uy = frame[ 1 ];
		this.uz = frame[ 2 ];
		this.vx = frame[ 3 ];
		this.vy = frame[ 4 ];
		this.vz = frame[ 5 ];
		this.nx = frame[ 6 ];
		this.ny = frame[ 7 ];
		this.nz = frame[ 8 ];
		this.z = z;
	}

	/**
	 * Returns the number of points in this contour.
	 *
	 * @return the number of points.
	 */
	public int size()
	{
		return contour.size();
	}

	/**
	 * Whether this contour limits the mesh interior: {@code true} for the outer
	 * contour(s) of the section, {@code false} for contours bordering a hole.
	 *
	 * @return {@code true} if this is an outer contour.
	 */
	public boolean isInterior()
	{
		return contour.isInterior();
	}

	/**
	 * Returns the area enclosed by this contour, in the plane of the section.
	 * Since the plane basis is orthonormal, this is also the area of the
	 * contour in the world frame.
	 *
	 * @return the contour area.
	 */
	public double area()
	{
		return contour.area();
	}

	/**
	 * Returns the world X coordinate of the specified contour point.
	 *
	 * @param i
	 *            the point index.
	 * @return the world X coordinate.
	 */
	public double x( final int i )
	{
		final double px = contour.x( i );
		final double py = contour.y( i );
		return ux * px + vx * py + nx * z;
	}

	/**
	 * Returns the world Y coordinate of the specified contour point.
	 *
	 * @param i
	 *            the point index.
	 * @return the world Y coordinate.
	 */
	public double y( final int i )
	{
		final double px = contour.x( i );
		final double py = contour.y( i );
		return uy * px + vy * py + ny * z;
	}

	/**
	 * Returns the world Z coordinate of the specified contour point.
	 *
	 * @param i
	 *            the point index.
	 * @return the world Z coordinate.
	 */
	public double z( final int i )
	{
		final double px = contour.x( i );
		final double py = contour.y( i );
		return uz * px + vz * py + nz * z;
	}

	/**
	 * Returns the world counterpart of the contour normal at the specified
	 * point, mapped through the plane basis. As in {@link Contour}, this is the
	 * in-plane component of the face normal that generated the contour point
	 * (the value used by {@link Slice#xRayCast}); it is perpendicular to the
	 * contour edge starting at this point, and generally not a unit vector.
	 *
	 * @param i
	 *            the point index.
	 * @param out
	 *            a 3-element array in which the world normal is written.
	 */
	public void normal( final int i, final double[] out )
	{
		final double cnx = contour.nx( i );
		final double cny = contour.ny( i );
		out[ 0 ] = ux * cnx + vx * cny;
		out[ 1 ] = uy * cnx + vy * cny;
		out[ 2 ] = uz * cnx + vz * cny;
	}

	@Override
	public String toString()
	{
		return "Contour3D [size=" + size() + ", isInterior=" + isInterior() + ", area=" + area() + "]";
	}
}
