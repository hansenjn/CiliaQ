package ciliaQ_jnh;
/** ===============================================================================
 * CiliaQ, a plugin for imagej - Version 0.2.2
 * 
 * Copyright (C) 2017-2026 Jan Niklas Hansen
 * First version: June 30, 2017  
 * This Version: November 11, 2026
 * 
 * Parts of the code were inherited from MotiQ
 * (https://github.com/hansenjn/MotiQ).
 * 
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation (http://www.gnu.org/licenses/gpl.txt )
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/gpl-3.0.html>.
 *    
 * For any questions please feel free to contact me (jan.hansen@uni-bonn.de).
* =============================================================================== */

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;

import ciliaQ_skeleton_analysis.AnalyzeSkeleton_;
import ciliaQ_skeleton_analysis.Point;
import ciliaQ_skeleton_analysis.SkeletonResult;
import ciliaQ_skeletonize3D.Skeletonize3D_;
import ij.IJ;
import ij.ImagePlus;
import ij.measure.Calibration;
import ij.process.FloatPolygon;

class Cilium{
	boolean excluded = false;
	boolean ciliumAvailable = false; // Was necessary from version v0.2.0 on where bbs can be kept without cilia
	
	Calibration cal;
	double calibration, voxelDepth;
	double skeletonBridgeGap = 0.0;	// Bridge skeleton pieces within this gap (calibrated unit); 0 = no bridges
	double skeletonSmoothing = 0.0;	// Smooth the skeleton path over this arc length (calibrated unit); 0 = not smoothed
	int skeletonBridges = 0;		// The number of bridges drawn into this cilium's skeleton
	int bitDepth;
		
	double xC = 0.0, yC = 0.0, zC = 0.0; // will be calibrated, not in Px
	int t; //0 <= t < nFrames
	double [][] points;	// [pointID][0=x,1=y,2=z,3=intensity,4=coveredSurface, 5 = C2, 6 = C3]
	
	int voxels = 0, 
		surfaceVoxels = 0,
		xMin = Integer.MAX_VALUE,
		yMin = Integer.MAX_VALUE,
		zMin = Integer.MAX_VALUE,
		xMax = 0,
		yMax = 0,
		zMax = 0;
	
	double volume = 0.0,
		surface = 0.0,
		sphereRadius,
		shapeComplexity,
		maximumSpan = -1.0,	// Implemented in v0.2.2: computed by calculateMaximumSpan(); stays -1.0 for a basal body without cilium
		
		colocalizedVolumeC2 = 0.0,
		colocalizedFractionC2 = 0.0,
		colocalizedVolumeC3 = 0.0,
		colocalizedFractionC3 = 0.0,
		
		colocalizedCompToBGVolumeC2 = 0.0,
		colocalizedCompToBGFractionC2 = 0.0,
		colocalizedCompToBGVolumeC3 = 0.0,
		colocalizedCompToBGFractionC3 = 0.0,
				
		maxCiliumIntensity = 0.0,
		maxTenPercentCiliumIntensity = 0.0,
		minCiliumIntensity = Double.POSITIVE_INFINITY,
		averageCiliumIntensity = 0.0,
		SDCiliumIntensity = 0.0,
		
		maxC2Intensity = 0.0,
		maxTenPercentC2Intensity = 0.0,
		minC2Intensity = Double.POSITIVE_INFINITY,
		averageC2Intensity = 0.0,
		SDC2Intensity = 0.0,
				
		maxC3Intensity = 0.0,
		maxTenPercentC3Intensity = 0.0,
		minC3Intensity = Double.POSITIVE_INFINITY,
		averageC3Intensity = 0.0,
		SDC3Intensity = 0.0;
	
	//Basal Body parameters (if applicable)
	boolean bbAvailable = false;
	double bbX, bbY, bbZ; // uncalibrated!
	double bbCenterIntensityC2, bbCenterIntensityC3;
	double bbIntensityRadius1C2, bbIntensityRadius1C3;
	double bbIntensityRadius2C2, bbIntensityRadius2C3;
	
	//Skeleton-related parameters
//	double [][] skeletonPoints;
	int foundSkl = 0,
		branches = 0;
	double treeLength = 0.0,
		largestShortestPathOfLargest;
	public boolean sklAvailable = false;
	private ArrayList<SklPoint> sklPointList; 	// point list in calibrated coordinates, referring to the original image
	
	double arcLength [];
	double profileC2 [], profileC3 [];
	double profileC2norm [], profileC3norm [];
	
	double orientationVector [];
	double bendingIndex = Double.NaN;
	
	public Cilium(ArrayList<CellPoint> ciliaPoints, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, boolean measureBasalBody, int channelBasalBody,
			int channelReconstruction, double gXY, double gZ, double intensityThresholds [], ProgressReporter progress,
			boolean skeletonize){
		this(ciliaPoints, imp, measureC2, channel2, measureC3, channel3, measureBasalBody, channelBasalBody,
				channelReconstruction, gXY, gZ, intensityThresholds, progress, skeletonize, 0.0, 0.0);
	}

	/**
	 * New in v0.2.2: as above; skeletonBridgeGap above 0 bridges the pieces of the skeleton across gaps of the object
	 * up to that gap (calibrated unit), see bridgeSkeletonPieces; skeletonSmoothing above 0 smooths the skeleton path
	 * over that arc length (calibrated unit), see smoothPath.
	 */
	public Cilium(ArrayList<CellPoint> ciliaPoints, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, boolean measureBasalBody, int channelBasalBody,
			int channelReconstruction, double gXY, double gZ, double intensityThresholds [], ProgressReporter progress,
			boolean skeletonize, double skeletonBridgeGap, double skeletonSmoothing){
		this.skeletonBridgeGap = skeletonBridgeGap;
		this.skeletonSmoothing = skeletonSmoothing;
		ciliumAvailable = true;
		
		bitDepth = imp.getBitDepth();
		cal = imp.getCalibration().copy();
		
		calibration = cal.pixelWidth; 
		voxelDepth = cal.pixelDepth;
				
		voxels = ciliaPoints.size();
		volume = voxels * calibration * calibration * voxelDepth;
		sphereRadius = Math.pow((double)((volume*3.0)/(4.0*Math.PI)), (double)1/3.0);
		
		points = new double [voxels][7];	
		//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5= C2 intensity, 6 = C3 intensity]
		
		{
			CellPoint p;
			for(int i = 0; i < voxels; i++){
				Arrays.fill(points [i], 0.0);
				
				p = ciliaPoints.get(i);
				if(i==0){
					t = p.t;
				}else{
					if(t!=p.t){
						progress.notifyMessage("Cilium not correctly assembled - inhomogeneous time", ProgressReporter.ERROR);
					}
				}
				points [i][0] = p.x * calibration;
				xC += points [i][0];
				if(p.x < xMin) xMin = p.x;
				if(p.x > xMax) xMax = p.x;
				
				points [i][1] = p.y * calibration;
				yC += points [i][1];
				if(p.y < yMin) yMin = p.y;
				if(p.y > yMax) yMax = p.y;
				
				points [i][2] = p.z * voxelDepth;
				zC += points [i][2];
				if(p.z < zMin) zMin = p.z;
				if(p.z > zMax) zMax = p.z;
				
				points [i][3] = p.intensity;				
				if(points [i][3] > maxCiliumIntensity) maxCiliumIntensity = points [i][3];
				if(points [i][3] < minCiliumIntensity) minCiliumIntensity = points [i][3];			
				averageCiliumIntensity += points [i][3];
				
				if(measureC2){
					points [i][5] = imp.getStack().getVoxel(p.x, p.y, imp.getStackIndex(channel2, (p.z)+1, (p.t)+1)-1);
					if(points [i][5] > maxC2Intensity) maxC2Intensity = points [i][5];
					if(points [i][5] < minC2Intensity) minC2Intensity = points [i][5];
					averageC2Intensity += points [i][5];
					if(points [i][5] != 0.0){
						colocalizedVolumeC2 += calibration * calibration * voxelDepth;
						if(points [i][5] > intensityThresholds[channel2-1]){
							colocalizedCompToBGVolumeC2 += calibration * calibration * voxelDepth;
						}
					}					
				}
				
				if(measureC3){
					points [i][6] = imp.getStack().getVoxel(p.x, p.y, imp.getStackIndex(channel3, (p.z)+1, (p.t)+1)-1);
					if(points [i][6] > maxC3Intensity) maxC3Intensity = points [i][6];
					if(points [i][6] < minC3Intensity) minC3Intensity = points [i][6];
					averageC3Intensity += points [i][6];
					if(points [i][6] != 0.0){
						colocalizedVolumeC3 += calibration * calibration * voxelDepth;
						if(points [i][6] > intensityThresholds[channel3-1]){
							colocalizedCompToBGVolumeC3 += calibration * calibration * voxelDepth;
						}
					}					
				}
								
				points [i][4] = p.getSurface(calibration, voxelDepth);
				if(points [i][4] > 0.0){
					surfaceVoxels++;
					surface += points [i][4];
				}
			}
		}
		
		xC /= (double) voxels;
		yC /= (double) voxels;
		zC /= (double) voxels;
		averageCiliumIntensity /= (double) voxels;
			
		if(measureC2){
			averageC2Intensity /= (double) voxels;
			colocalizedFractionC2 = colocalizedVolumeC2 / volume;
			colocalizedCompToBGFractionC2 = colocalizedCompToBGVolumeC2 / volume;
		}
		if(measureC3){
			averageC3Intensity /= (double) voxels;
			colocalizedFractionC3 = colocalizedVolumeC3 / volume;
			colocalizedCompToBGFractionC3 = colocalizedCompToBGVolumeC3 / volume;
		}		
		
		//Determine diffusity
		{
			double sphereSurface = (Math.PI * Math.pow(sphereRadius,2) * 4);
			shapeComplexity = (double)surface/sphereSurface;	
		}	
		
		//Determine maximum span
		calculateMaximumSpan(ciliaPoints);		// NEW in v0.2.2
		
		for(int i = 0; i < voxels; i++){
			SDCiliumIntensity += Math.pow(points [i][3] - averageCiliumIntensity, 2.0);			
			if(measureC2){
				SDC2Intensity += Math.pow(points [i][5] - averageC2Intensity, 2.0);
			}
			if(measureC3){
				SDC3Intensity += Math.pow(points [i][6] - averageC3Intensity, 2.0);
			}
		}
		SDCiliumIntensity /= voxels-1.0;
		SDCiliumIntensity = Math.sqrt(SDCiliumIntensity);			
		if(measureC2){
			SDC2Intensity /= voxels-1.0;
			SDC2Intensity = Math.sqrt(SDC2Intensity);
		}					
		if(measureC3){
			SDC3Intensity /= voxels-1.0;
			SDC3Intensity = Math.sqrt(SDC3Intensity);
		}
			
		
		//determine skeletonData
		orientationVector = new double [3];
		Arrays.fill(orientationVector, Double.NaN);
		if(skeletonize){
			this.reconstructSkeleton(gXY, gZ, measureBasalBody, channelBasalBody, imp, 
					measureC2, channel2, measureC3, channel3, channelReconstruction, progress);
		}
		
		//determine maxTenPercent Data
		this.determineMaxTenPercentIntensityValues(measureC2, measureC3);
	}
	
	/**
	 * Create a Cilium object that has only a basal body and no cilium
	 * Implemented from Version v0.2.0 on
	 * @param basalBodyWithoutCilium: The basal body to be added without cilium
	 * @param frameIndex: 0-based index of the frame this basal body was detected in.
	 * @param imp: ImagePlus of the image analyzed
	 * @param measureC2: inherit setting in CiliaQMain
	 * @param channel2: inherit setting in CiliaQMain
	 * @param measureC3: inherit setting in CiliaQMain
	 * @param channel3: inherit setting in CiliaQMain
	 * @param measureBasalBody: inherit setting in CiliaQMain
	 * @param channelBasalBody: inherit setting in CiliaQMain
	 * @param channelReconstruction: inherit setting in CiliaQMain
	 * @param gXY: the gaussian blur sigma in XY for the blur applied during skeletonization
	 * @param gZ: the gaussian blur sigma in Z for the blur applied during skeletonization
	 * @param intensityThresholds: the intensity thresholds determined for the image
	 * @param progress: the ProgressReporter open to print log / warning /error messages
	 * @param skeletonize: set true if skeletonization and, in turn, length measurement should be done
	 */
	public Cilium(Uncalibrated3DPoint basalBodyWithoutCilium, int frameIndex, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, boolean measureBasalBody, int channelBasalBody,
			int channelReconstruction, double gXY, double gZ, double intensityThresholds [], ProgressReporter progress,
			boolean skeletonize){

		this.bitDepth = imp.getBitDepth();
		this.cal = imp.getCalibration().copy();

		this.calibration = cal.pixelWidth;
		this.voxelDepth = cal.pixelDepth;
		this.t = frameIndex;
		
		/*	The box is the basal body's voxel: a time-lapse object takes its box over all its frames, so a frame that
		 *	holds only the basal body keeps the object's images (_C<n>.tif, the 3D render) around the cilium. */
		this.xMin = this.xMax = (int) Math.round(basalBodyWithoutCilium.x);
		this.yMin = this.yMax = (int) Math.round(basalBodyWithoutCilium.y);
		this.zMin = this.zMax = (int) Math.round(basalBodyWithoutCilium.z);
			
		this.minCiliumIntensity = 0.0;
		this.minC2Intensity = 0.0;
		this.minC3Intensity = 0.0;
		
		this.orientationVector = new double[]{0.0,0.0,0.0};
		
		this.ciliumAvailable = false;
		
		addBasalBody(basalBodyWithoutCilium, imp, measureC2, channel2, measureC3, channel3, channelReconstruction, progress);		
	}
		
	/**
	 * Bridge the trees of a skeleton across gaps of the object up to the join gap, so that the length and
	 * the profiles run across a gap that joining (CiliaQMain.joinParticles) bridged in the object. A bridge is a
	 * straight line between end points of different trees whose part outside the object is at most the gap (the
	 * skeleton's ends lie inside the object, so the line is longer than the gap); the shortest lines first. The bridges
	 * go into the skeleton image only. An end point takes one bridge (a single-vertex tree two), so no branch forms at
	 * a bridge, and a bridge never connects trees that are already connected, so no loop forms.
	 *
	 * @param skl		the skeleton image (8-bit, skeleton voxels 255; its calibration in the image's unit)
	 * @param graphs	the trees of skl, from the skeleton analysis (AnalyzeSkeleton_.getGraphs)
	 * @param obj		the object, voxel for voxel as skl (above 0 = object), see upscaledObjectImage
	 * @param gap		in the image's calibrated unit, above 0
	 * @return			the number of bridges drawn
	 * 
	 * New in v0.2.2
	 */
	private int bridgeSkeletonPieces(ImagePlus skl, ciliaQ_skeleton_analysis.Graph [] graphs, ImagePlus obj, double gap){
		if(graphs == null || graphs.length < 2 || !(gap > 0.0)) {
			return 0;
		}
		
		Calibration sc = skl.getCalibration();
		// the calibration of the upscaled skeleton image (the scaler divides it by the scale); 1 where it is missing
		double pw = sc.pixelWidth > 0 ? sc.pixelWidth : 1.0, ph = sc.pixelHeight > 0 ? sc.pixelHeight : 1.0,
				pd = sc.pixelDepth > 0 ? sc.pixelDepth : 1.0;

		// the end points of every tree {x, y, z, tree, bridges left}
		ArrayList<int[]> ends = new ArrayList<int[]>();
		for (int g = 0; g < graphs.length; g++) {
			if (graphs[g] == null)
				continue;
			ArrayList<ciliaQ_skeleton_analysis.Vertex> vs = graphs[g].getVertices();
			for (int v = 0; v < vs.size(); v++) {
				int nb = vs.get(v).getBranches().size();
				if (nb > 1 || vs.get(v).getPoints().isEmpty()) {
					continue; // a junction, or no point
				}
				ciliaQ_skeleton_analysis.Point p = vs.get(v).getPoints().get(0);
				ends.add(new int[] { p.x, p.y, p.z, g, nb == 0 ? 2 : 1 });
			}
		}

		// candidate bridges: end points of different trees whose line runs at most the gap outside the object
		ArrayList<double[]> candidates = new ArrayList<double[]>(); // {length, end a, end b}
		for (int a = 0; a < ends.size(); a++) {
			for (int b = a + 1; b < ends.size(); b++) {
				int[] ea = ends.get(a), eb = ends.get(b);
				if (ea[3] == eb[3]) continue;
				double ex = (ea[0] - eb[0]) * pw,
						ey = (ea[1] - eb[1]) * ph,
						ez = (ea[2] - eb[2]) * pd;
				double d = Math.sqrt(ex * ex + ey * ey + ez * ez);
				if (lengthOutsideObject(obj, ea, eb, d) <= gap)
					candidates.add(new double[] { d, a, b });
			}
		}
		Collections.sort(candidates, (u, v) -> Double.compare(u[0], v[0]));

		int[] parent = new int[graphs.length]; // union-find over the trees
		for (int g = 0; g < parent.length; g++)
			parent[g] = g;
		int bridges = 0;
		for (double[] c : candidates) {
			int[] ea = ends.get((int) c[1]), eb = ends.get((int) c[2]);
			if (ea[4] == 0 || eb[4] == 0)
				continue; // an end point already bridged: a second bridge would make a branch
			int ra = treeRoot(parent, ea[3]), rb = treeRoot(parent, eb[3]);
			if (ra == rb)
				continue; // already connected: a bridge would make a loop
			parent[ra] = rb;
			ea[4]--;
			eb[4]--;
			drawSkeletonLine(skl.getStack(), ea[0], ea[1], ea[2], eb[0], eb[1], eb[2]);
			bridges++;
		}
		return bridges;
	}

	/** 
	 * union-find root of a skeleton tree.
	 * 
	 * New in v0.2.2: 
	 **/
	private int treeRoot(int [] parent, int g){
		while(parent [g] != g){
			parent [g] = parent [parent [g]];
			g = parent [g];
		}
		return g;
	}

	/** The length of the straight line between two end points {x, y, z, ...} that runs outside the
	 *  object (obj voxel 0), from the line's samples: each sample outside counts one step (length / steps). 
	 *  
	 *  New in v0.2.2: 
	 **/
	private double lengthOutsideObject(ImagePlus obj, int [] a, int [] b, double length){
		int n = Math.max(Math.abs(b [0] - a [0]), Math.max(Math.abs(b [1] - a [1]), Math.abs(b [2] - a [2])));
		if(n == 0)	return 0.0;
		int outside = 0;
		for(int s = 1; s < n; s++){
			double f = (double) s / (double) n;
			int x = (int) Math.round(a [0] + f * (b [0] - a [0])), y = (int) Math.round(a [1] + f * (b [1] - a [1])),
					z = (int) Math.round(a [2] + f * (b [2] - a [2]));
			if(obj.getStack().getVoxel(x, y, z) <= 0.0)	outside++;
		}
		return length * outside / (double) n;
	}

	/** 
	 * a straight line of skeleton voxels (255) from (x0, y0, z0) to (x1, y1, z1), 26-connected.
	 * 
	 * New in v0.2.2*/
	private void drawSkeletonLine(ij.ImageStack st, int x0, int y0, int z0, int x1, int y1, int z1){
		int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
		for(int s = 0; s <= n; s++){
			double f = n == 0 ? 0.0 : (double) s / (double) n;
			st.setVoxel((int) Math.round(x0 + f * (x1 - x0)), (int) Math.round(y0 + f * (y1 - y0)),
					(int) Math.round(z0 + f * (z1 - z0)), 255.0);
		}
	}

	/**
	 * The object as reconstructSkeleton builds the skeleton image (the same size, offsets and
	 * upscaling), before the blur: the reference for a bridge's part outside the object. Built only when a skeleton
	 * has more than one tree and bridging is on, so the usual cilium costs nothing.
	 * 
	 * New in v0.2.2
	 */
	private ImagePlus upscaledObjectImage(double gXY, double gZ){
		int width = xMax - xMin + 1 + 4 + (int) Math.round(gXY*5.0),
			height = yMax - yMin + 1 + 4 + (int) Math.round(gXY*5.0),
			slices = zMax - zMin + 1 + 2 + (int) Math.round(gZ*5.0);
		boolean flat = zMax - zMin == 0;
		ImagePlus o = IJ.createImage("Object image", "8-bit", width, height, 1, flat ? 1 : slices, 1);
		o.setCalibration(cal);
		for(int i = 0; i < voxels; i++){
			o.getStack().setVoxel((int)Math.round(points [i][0] / calibration) - xMin + 2 + (int) Math.round(gXY*2.5),
					(int)Math.round(points [i][1] / calibration) - yMin + 2 + (int) Math.round(gXY*2.5),
					flat ? 0 : (int)Math.round(points [i][2] / voxelDepth) - zMin + 1 + (int) Math.round(gZ*2.5),
					255.0);
		}
		ImagePlus up = new ScalerJNH().getScaled(o, 3.0, 3.0, flat ? 1.0 : 3.0);
		setUpscaledCalibration(up, flat);	// New in v0.2.2: also for images without calibration (Addressing issue #15)
		return up;
	}

	/**
	 * Determines skeleton data (3D)
	 * */
	private void reconstructSkeleton(double gXY, double gZ, boolean measureBasalBody, int basalBodyC, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, int channelReconstruction,
			ProgressReporter progress){
		int width = xMax - xMin + 1 + 4 + (int) Math.round(gXY*5.0),
			height = yMax - yMin + 1 + 4 + (int) Math.round(gXY*5.0),
			slices = zMax - zMin + 1 + 2 + (int) Math.round(gZ*5.0);
		
		//generate a binary image to calculate skeleton parameters		
		ImagePlus particleImp;		
		if(zMax - zMin == 0) {
			particleImp = IJ.createImage("Particle image", "8-bit", width, height, 1, 1, 1);
			particleImp.setCalibration(cal);
			for(int i = 0; i < voxels; i++){
				particleImp.getStack().setVoxel((int)Math.round(points [i][0] / calibration) - xMin + 2 + (int) Math.round(gXY*2.5),
						(int)Math.round(points [i][1] / calibration) - yMin + 2 + (int) Math.round(gXY*2.5),
						0,
						255.0);
			}
			
			//Upscale image for higher precision
			{
				ScalerJNH scaler = new ScalerJNH();
				particleImp = scaler.getScaled(particleImp, 3.0, 3.0, 1.0);
				setUpscaledCalibration(particleImp, true);	// New in v0.2.2: also for images without calibration (Issue #15)
			}
						
			//Gaussfilter
			if(!(gXY == 0)){
				particleImp.getProcessor().blurGaussian(3.0*gXY);
			}
		}else{
			particleImp = IJ.createImage("Particle image", "8-bit", width, height, 1, slices, 1);
			particleImp.setCalibration(cal);
			for(int i = 0; i < voxels; i++){
				particleImp.getStack().setVoxel((int)Math.round(points [i][0] / calibration) - xMin + 2 + (int) Math.round(gXY*2.5),
						(int)Math.round(points [i][1] / calibration) - yMin + 2 + (int) Math.round(gXY*2.5),
						(int)Math.round(points [i][2] / voxelDepth) - zMin + 1 + (int) Math.round(gZ*2.5),
						255.0);
			}

			//Upscale image for higher precision
			{
				ScalerJNH scaler = new ScalerJNH();
				particleImp = scaler.getScaled(particleImp, 3.0, 3.0, 3.0);
				setUpscaledCalibration(particleImp, false);	// New in v0.2.2: also for images without calibration (Issue #15)
			}
			
			//Gaussfilter
			if(!(gXY == 0 && gZ == 0)){
				DecimalFormat gaussformat = new DecimalFormat("#0.0");
				gaussformat.setDecimalFormatSymbols(new DecimalFormatSymbols(Locale.US));
				IJ.run(particleImp, "Gaussian Blur 3D...", "x=" + gaussformat.format(3*gXY) + " y=" + gaussformat.format(3*gXY) + " z=" + gaussformat.format(3*gZ));
			}
		}
			
		Skeletonize3D_ skelProc = new Skeletonize3D_();
		skelProc.setup("", particleImp);
		skelProc.run(particleImp.getProcessor());
		
		AnalyzeSkeleton_ skel = new AnalyzeSkeleton_();
		skel.calculateShortestPath = true;
		skel.setup("", particleImp);
		
		//Hints for programming: run(int pruneIndex, boolean pruneEnds, boolean shortPath, ImagePlus origIP, boolean silent, boolean verbose)
		SkeletonResult sklRes = skel.run(AnalyzeSkeleton_.NONE, false, true, null, true, false);
		foundSkl = sklRes.getNumOfTrees();
		
		/*
		 * New in v0.2.2: Bridge the trees within the join gap
		 * 
		 * What is done:
		 * The upscaled object image is built. After bridging, the skeleton is thinned once
		 * more (where a bridge meets its tree at an angle it can touch two voxels, and
		 * thinning removes that corner, keeping the connections) and analysed again, so
		 * the length and the profiles run across the bridges.
		 */
		if(foundSkl > 1 && skeletonBridgeGap > 0.0){
			ImagePlus objectImp = upscaledObjectImage(gXY, gZ);
			skeletonBridges = bridgeSkeletonPieces(particleImp, skel.getGraphs(), objectImp, skeletonBridgeGap);
			objectImp.changes = false;
			objectImp.close();
			if(skeletonBridges > 0){
				progress.notifyMessage("Skeleton: " + skeletonBridges + " bridge(s) drawn across joined gaps (join gap "
						+ skeletonBridgeGap + ")", ProgressReporter.LOG);	// so a length across a bridge can be traced
				skelProc = new Skeletonize3D_();
				skelProc.setup("", particleImp);
				skelProc.run(particleImp.getProcessor());
				skel = new AnalyzeSkeleton_();
				skel.calculateShortestPath = true;
				skel.setup("", particleImp);
				sklRes = skel.run(AnalyzeSkeleton_.NONE, false, true, null, true, false);
				foundSkl = sklRes.getNumOfTrees();
			}
		}

		if(foundSkl == 1){
			ArrayList<ciliaQ_skeleton_analysis.Point>[] shortestPath = skel.getShortestPathPoints();	//Skl Points are integers
			
			//From v0.1.6 on, for simplicity, this command gives the coordinates matching to the original image
			sklPointList = getSortedList(shortestPath, sklRes, measureBasalBody, basalBodyC, imp, progress, particleImp, gXY, gZ);
			if(skeletonSmoothing > 0.0 && sklPointList != null) {
				sklPointList = smoothPath(sklPointList, skeletonSmoothing);
			}
		}
		
		determineSkeletonParameters(imp, measureC2, channel2, measureC3, channel3, channelReconstruction, sklRes);
		
		particleImp.changes = false;
		particleImp.close();
	}
	
	/**
	 * The skeleton path smoothed by a moving average over the arc length window
	 * (window / 2 on each side, narrower near the ends, so the first and the last
	 * point stay in place).
	 *
	 * New in V0.2.2
	 *
	 * @param list	the path's points in order, calibrated
	 * @param window	the arc length to average over (calibrated unit)
	 */
	private ArrayList<SklPoint> smoothPath(ArrayList<SklPoint> list, double window){
		int n = list.size();
		if(n < 3) {
			return list;
		}
		double [] arclength = new double [n];
		for(int i = 1; i < n; i++) {
			arclength [i] = arclength [i-1] + getDistance(list.get(i), list.get(i-1));
		}
		
		ArrayList<SklPoint> out = new ArrayList<SklPoint>(n);
		for(int i = 0; i < n; i++){
			double half = Math.min(window / 2.0, Math.min(arclength [i], arclength [n-1] - arclength [i]));	// as far on both sides
			int a = i, b = i;
			while(a > 0 && arclength [i] - arclength [a-1] <= half)	a--;
			while(b < n-1 && arclength [b+1] - arclength [i] <= half)	b++;
			double x = 0.0, y = 0.0, z = 0.0;
			for(int j = a; j <= b; j++){
				x += list.get(j).x;
				y += list.get(j).y;
				z += list.get(j).z;
			}
			out.add(new SklPoint(x / (b - a + 1), y / (b - a + 1), z / (b - a + 1)));
		}
		return out;
	}
	
	private boolean determineSkeletonParameters(ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3,
			int channelReconstruction, SkeletonResult sklRes) {
		if(foundSkl != 1 || sklPointList == null){
			return false;
		}
		
		sklAvailable = true;
		sklPointList.trimToSize();	
		
		arcLength = new double [sklPointList.size()];
		profileC2 = new double [sklPointList.size()];
		profileC3 = new double [sklPointList.size()];
		profileC2norm = new double [sklPointList.size()];
		profileC3norm = new double [sklPointList.size()];
							
		arcLength [0] = 0.0;
		for(int i = 0; i < sklPointList.size(); i++){				
			if(i!=0){
				arcLength [i] = arcLength [i-1] + getDistance(sklPointList.get(i),sklPointList.get(i-1));					
			}
//				progress.notifyMessage("x	"+ sklPointList.get(i).x + "	y	" + sklPointList.get(i).y + "	z	" + sklPointList.get(i).z 
//					+ "	al	" + i + ":	" + arcLength [i], ProgressReporter.LOG);
			
			if(measureC2){
				profileC2 [i] = this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channel2);
//					progress.notifyMessage("C2: " + profileC2[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				if(!Double.isNaN(profileC2[i])){
					profileC2norm [i] = profileC2 [i] / this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channelReconstruction);						
				}
//					progress.notifyMessage("C2: " + profileC2[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				
			}
			if(measureC3){
				profileC3 [i] = this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channel3);
//					progress.notifyMessage("C3: " + profileC3[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				if(!Double.isNaN(profileC3 [i])){
					profileC3norm [i] = profileC3 [i] / this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channelReconstruction);
				}
//					progress.notifyMessage("C3: " + profileC3[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
			}
		}
		
		if(sklRes != null) {
			int [] sBranches = sklRes.getBranches();
			double [] sAvBrL = sklRes.getAverageBranchLength();
			ArrayList<Double> lst = sklRes.getShortestPathList();
			
			double maxValue = 0.0;
			int largestSklID = 0;
			for(int i = 0; i < foundSkl; i++){
				if(lst.get(i)>maxValue){
					maxValue = lst.get(i);
					largestSklID = i;
				}
			}
			branches += sBranches [largestSklID];
			treeLength += sAvBrL[largestSklID] * sBranches[largestSklID];
			
			// if smoothed: the length of the smoothed path (the skeleton analysis measured the voxel steps of the upscaled path)
			largestShortestPathOfLargest += skeletonSmoothing > 0.0 ? arcLength [arcLength.length-1] : lst.get(largestSklID);
		}
		
		orientationVector [0] = sklPointList.get(sklPointList.size()-1).x - sklPointList.get(0).x;
		orientationVector [1] = sklPointList.get(sklPointList.size()-1).y - sklPointList.get(0).y;
		orientationVector [2] = sklPointList.get(sklPointList.size()-1).z - sklPointList.get(0).z;
		
		//arcLength / eucledian distance of first to last point
		bendingIndex = arcLength[arcLength.length-1] 
				/ Math.sqrt(Math.pow(orientationVector [0], 2.0) + Math.pow(orientationVector [1], 2.0) + Math.pow(orientationVector [2], 2.0));
			
		return true;
	}
	
	/**
	 * Adds a basal body to cilium, compute BB parameters, readjust the cilium length accordingly
	 * In turn the length and profile is going to be adjusted based on the BB coordinate
	 * @param pointBB: The PartPoint describing the center of the basal body in the original image, in Pixel/Voxel
	 * @param imp: The input image
	 * @param measureC2: from user settings, referring to whether intensity in channel 2 (= "A") shall be measured
	 * @param channel2: from user settings, describing the channel ID for channel 2 = "channel A" (>=1, <= number of channels)
	 * @param measureC3: from user settings, referring to whether intensity in channel 3 (= "B") shall be measured
	 * @param channel3: from user settings, describing the channel ID for channel 3 = "channel B" (>=1, <= number of channels)
	 * @param channelReconstruction: from user settings, describing the channel ID for the channel with the segmented cilia
	 * @param progress: The ProgressReporter attached to this
	 * @return true if successful, otherwise returns false
	 * 
	 * New in CiliaQ v0.2.0
	 */
	public boolean addBasalBody(Uncalibrated3DPoint pointBB,
			ImagePlus imp, 
			boolean measureC2, int channel2, 
			boolean measureC3, int channel3, 
			int channelReconstruction,
			ProgressReporter progress) {
		
		this.bbX = pointBB.x;
		this.bbY = pointBB.y;
		this.bbZ = pointBB.z;
		
		if(!this.computeBBIntensityParameters(pointBB, imp, measureC2, channel2, measureC3, channel3, channelReconstruction, progress)) {
			System.out.println("BB Intensity parameters incomplete.");
		}
		
		if(!this.addBBToSkeleton(pointBB, imp, measureC2, channel2, measureC3, channel3, channelReconstruction, progress)) {
			System.out.println("BB Skeleton parameters incomplete.");
		}
		
		bbAvailable = true;
		
		return true;
	}
	
	/**
	 * Determine basal body Intensity parameters
	 * @param pointBB: The PartPoint describing the center of the basal body in the original image, in Pixel/Voxel
	 * @param imp: The input image
	 * @param measureC2: from user settings, referring to whether intensity in channel 2 (= "A") shall be measured
	 * @param channel2: from user settings, describing the channel ID for channel 2 = "channel A" (>=1, <= number of channels)
	 * @param measureC3: from user settings, referring to whether intensity in channel 3 (= "B") shall be measured
	 * @param channel3: from user settings, describing the channel ID for channel 3 = "channel B" (>=1, <= number of channels)
	 * @param channelReconstruction: from user settings, describing the channel ID for the channel with the segmented cilia
	 * @param progress: The ProgressReporter attached to this
	 * @return true if successful, otherwise returns false 
	 * 
	 * New in CiliaQ v0.2.0
	 */
	private boolean computeBBIntensityParameters(Uncalibrated3DPoint pointBB,
			ImagePlus imp, 
			boolean measureC2, int channelC2, 
			boolean measureC3, int channelC3, 
			int channelReconstruction,
			ProgressReporter progress) {
		
		/*
		 * Bug fix in V0.2.2:
		 * 
		 * The measurement radii were the literals 1.0 and 2.0, interpreted in WHATEVER UNIT the
		 * image carries, while the column header interpolates that unit. So a nanometre-calibrated
		 * image was measured with a 1 nm sphere -- smaller than one voxel -- under a header reading
		 * "A intensity within 1 nanometer to basal body".
		 *
		 * Cilia are a fixed physical scale (~1-20 micron), so the radius is defined in MICRONS and
		 * converted into the image's unit. Micron-calibrated data -- every published analysis --
		 * converts by 1.0 and reproduces byte-identically.
		 */
		final double rInner = tools.micronToImageUnit(cal, 1.0);
		final double rOuter = tools.micronToImageUnit(cal, 2.0);
		
		if(measureC2) {
			//Note: Fixed a bug in V0.2.2 - before pointBB.z was multiplied with the x,y calibration value not voxelDepth
			this.bbCenterIntensityC2 = getInterpolatedIntensity2D(imp,
					new SklPoint (pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth),
					channelC2);
			this.bbIntensityRadius1C2 = this.getIntensityWithinRadius(imp,
					channelC2, 
					pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth,
					rInner);
			this.bbIntensityRadius2C2 = this.getIntensityInRing(imp,
					channelC2, 
					pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth,
					rInner, rOuter);
		}
		if(measureC3) {
			//Note: Fixed a bug in V0.2.2 - before pointBB.z was multiplied with the x,y calibration value not voxelDepth
			this.bbCenterIntensityC3 = getInterpolatedIntensity2D(imp,
					new SklPoint (pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth),
					channelC3);
			this.bbIntensityRadius1C3 = this.getIntensityWithinRadius(imp,
					channelC3, 
					pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth,
					rInner);
			this.bbIntensityRadius2C3 = this.getIntensityInRing(imp,
					channelC3, 
					pointBB.x*calibration, pointBB.y*calibration, pointBB.z*voxelDepth,
					rInner, rOuter);
		}	
		
		return true;
	}
	
	/**
	 * Measure the average intensity within a circle around a point of interest
	 * New: August 20, 2024
	 * @param imp: The image to measure in.
	 * @param channel: the channel to measure in. 1 <= channel <= nr of channels.
	 * @param pointX: the x coordinate of the point to measure around, specified in calibrated units.
	 * @param pointY: the y coordinate of the point to measure around, specified in calibrated units.
	 * @param pointZ: the z/slice coordinate of the point to measure around, specified in calibrated units.
	 * @param radius: the radius around the point to measure within, specified in calibrated units.
	 * @return the average pixel intensity within the radius specified
	 * 
	 * New in CiliaQ v0.2.0
	 */
	private double getIntensityWithinRadius(ImagePlus imp, int channel, double pointX, double pointY, double pointZ, double radius) {
		double intensity = 0.0;
		int ct = 0;
		for(int iz = (int) Math.round((pointZ - radius)/ voxelDepth); iz <= (int) Math.round((pointZ + radius)/ voxelDepth); iz++){
			for(int ix = (int) Math.round((pointX - radius)/ calibration); ix <= (int) Math.round((pointX + radius)/ calibration); ix++){
				for(int iy = (int) Math.round((pointY - radius)/ calibration); iy <= (int) Math.round((pointY + radius)/ calibration); iy++){
					if(getDistance(new SklPoint(ix*calibration,iy*calibration,iz*voxelDepth), new SklPoint(pointX,pointY,pointZ)) <= radius){
						// v0.2.2: z checked against the stack (before: getStackIndex moved a plane outside the stack to the first or last plane)
						if(ix >= 0 && ix < imp.getWidth() 
								&& iy >= 0 && iy < imp.getHeight() 
								&& iz >= 0 && iz < imp.getNSlices()){
							intensity += imp.getStack().getVoxel(ix,iy,imp.getStackIndex(channel, iz+1, t+1)-1);
							ct++;
						}							
					}
				}
			}
		}
		intensity /= (double)ct;
	
		return intensity;
	}
	
	/**
	 * Measure the average intensity within a circular ring around a point of interest
	 * New: August 20, 2024
	 * @param imp: The image to measure in.
	 * @param channel: the channel to measure in. 1 <= channel <= nr of channels.
	 * @param pointX: the x coordinate of the point to measure around, specified in calibrated units.
	 * @param pointY: the y coordinate of the point to measure around, specified in calibrated units.
	 * @param pointZ: the z/slice coordinate of the point to measure around, specified in calibrated units.
	 * @param innerRadius: the minimum radius for pixels to be included in average, specified in calibrated units.
	 * @param outerRadius: the maximum radius for pixels to be included in average, specified in calibrated units.
	 * @return the average pixel intensity within the radius specified
	 * 
	 * New in CiliaQ v0.2.0
	 */
	private double getIntensityInRing(ImagePlus imp, int channel, 
			double pointX, double pointY, double pointZ,
			double innerRadius, double outerRadius) {
		double intensity = 0.0;
		int ct = 0;
		for(int iz = (int) Math.round((pointZ - outerRadius)/ voxelDepth); iz <= (int) Math.round((pointZ + outerRadius)/ voxelDepth); iz++){
			for(int ix = (int) Math.round((pointX - outerRadius)/ calibration); ix <= (int) Math.round((pointX + outerRadius)/ calibration); ix++){
				for(int iy = (int) Math.round((pointY - outerRadius)/ calibration); iy <= (int) Math.round((pointY + outerRadius)/ calibration); iy++){
						if(getDistance(new SklPoint(ix*calibration,iy*calibration,iz*voxelDepth), new SklPoint(pointX,pointY,pointZ)) >= innerRadius){
							if(getDistance(new SklPoint(ix*calibration,iy*calibration,iz*voxelDepth), new SklPoint(pointX,pointY,pointZ)) <= outerRadius){
								// v0.2.2: z checked against the stack (before: getStackIndex moved a plane outside the stack to the first or last plane)
								if(ix >= 0 && ix < imp.getWidth()
										&& iy >= 0 && iy < imp.getHeight() 
										&& iz >= 0 && iz < imp.getNSlices()){
								intensity += imp.getStack().getVoxel(ix,iy,imp.getStackIndex(channel, iz+1, t+1)-1);
								ct++;
							}
						}							
					}
				}
			}
		}
		intensity /= (double)ct;
	
		return intensity;
	}
	
	/**
	 * Adds the basal body to the length skeleton and recalculates results.
	 * @param pointBB: The UncalibratedPoint describing the center of the basal body in the original image, in Pixel/Voxel
	 * @param imp: The input image
	 * @param measureC2: from user settings, referring to whether intensity in channel 2 (= "A") shall be measured
	 * @param channel2: from user settings, describing the channel ID for channel 2 = "channel A" (>=1, <= number of channels)
	 * @param measureC3: from user settings, referring to whether intensity in channel 3 (= "B") shall be measured
	 * @param channel3: from user settings, describing the channel ID for channel 3 = "channel B" (>=1, <= number of channels)
	 * @param channelReconstruction: from user settings, describing the channel ID for the channel with the segmented cilia
	 * @param progress: The ProgressReporter attached to this
	 * @return true if successful, otherwise returns false
	 * 
	 * New in CiliaQ v0.2.0
	 */
	private boolean addBBToSkeleton(Uncalibrated3DPoint pointBB,
			ImagePlus imp, 
			boolean measureC2, int channel2, 
			boolean measureC3, int channel3, 
			int channelReconstruction,
			ProgressReporter progress){
		if(foundSkl == 0 && ciliumAvailable) {
			/*
			 * No skeleton available. Thus, we create one based on the basal body coordinate and the center of the cilium.
			 */
			double [] centerCoord = new double [] {xC, yC, zC};
			double sklBBDistance = getDistanceInPx(pointBB,centerCoord);
			
			sklPointList = new ArrayList<SklPoint>((int)Math.round(sklBBDistance*3.0)+1);
			for(int p = 0; p < sklBBDistance*3; p++) {
				sklPointList.add(new SklPoint(centerCoord[0] + p / (sklBBDistance*3.0) * (pointBB.x*calibration-centerCoord[0]),
						centerCoord[1] + p / (sklBBDistance*3.0) * (pointBB.y*calibration-centerCoord[1]),
						centerCoord[2] + p / (sklBBDistance*3.0) * (pointBB.z*voxelDepth-centerCoord[2])));
			}
			sklPointList.add(new SklPoint(pointBB.x * calibration,pointBB.y * calibration,pointBB.z * voxelDepth));			
			Collections.reverse(sklPointList);
			sklAvailable = true;
			
			determineSkeletonParameters(imp, measureC2, channel2, measureC3, channel3, channelReconstruction, null);
			
			largestShortestPathOfLargest = getRealDistance(pointBB,centerCoord); // This corresponds to the parameter called length in output file
		}else if(foundSkl !=1 && !ciliumAvailable){
			/*
			 * No skeleton available, no cilium availabble Thus, we create one based on the basal body coordinate only.
			 */			
			sklPointList = new ArrayList<SklPoint>(1);
			sklPointList.add(new SklPoint(pointBB.x * calibration,pointBB.y * calibration,pointBB.z * voxelDepth));
						
			sklAvailable = true;
			
			determineSkeletonParameters(imp, measureC2, channel2, measureC3, channel3, channelReconstruction, null);
			
			largestShortestPathOfLargest = 0.0; // This corresponds to the parameter called length in output file	
		}else if(foundSkl == 1 && sklPointList != null){
			/*
			 * Skeleton is available, so we add basal body to it.
			 */
			sklPointList.trimToSize();
			
			/*
			 *  Check which point is closer to BB, begin or end.
			 *  If end closer then we do not need to reverse it now that we are adding the BB to the end.
			 *  Otherwise we need to reverse here.
			 *  The list is reversed back at the end when BB has been added to end.
			 */
			if(getRealDistance(pointBB,this.getFirstSkeletonCoordinate()) < getRealDistance(pointBB,this.getLastSkeletonCoordinate()) ){
				Collections.reverse(sklPointList);
			}
									
			/**
			 * Add to the end of the point list points between first skeleton point and basal body
			 */
			double [] lastCoord = getLastSkeletonCoordinate();
			double sklBBDistance = getDistanceInPx(pointBB,lastCoord);
//			IJ.log("sklBBdist " + sklBBDistance + ". " + pointBB.x + " " + pointBB.y + " " + pointBB.z + " " 
//					+ lastCoord[0] + " " + lastCoord[1] + " " + lastCoord[2]);
			sklPointList.ensureCapacity(sklPointList.size()+(int)Math.round(sklBBDistance*3.0));
			for(int p = 1; p < sklBBDistance*3; p++) {
				sklPointList.add(new SklPoint(lastCoord[0] + p / (sklBBDistance*3.0) * (pointBB.x*calibration-lastCoord[0]),
						lastCoord[1] + p / (sklBBDistance*3.0) * (pointBB.y*calibration-lastCoord[1]),
						lastCoord[2] + p / (sklBBDistance*3.0) * (pointBB.z*voxelDepth-lastCoord[2])));
//				IJ.log("add point " + lastCoord[0] + p / (sklBBDistance*3.0) * (pointBB.x*calibration-lastCoord[0]) + " - " 
//						+ lastCoord[1] + p / (sklBBDistance*3.0) * (pointBB.y*calibration-lastCoord[1]) + " - " 
//						+ lastCoord[2] + p / (sklBBDistance*3.0) * (pointBB.z*voxelDepth-lastCoord[2]));
			}
			sklPointList.add(new SklPoint(pointBB.x * calibration,pointBB.y * calibration,pointBB.z * voxelDepth));		
			sklPointList.trimToSize();	
			Collections.reverse(sklPointList);
			sklAvailable = true;
			
			determineSkeletonParameters(imp, measureC2, channel2, measureC3, channel3, channelReconstruction, null);
			
			largestShortestPathOfLargest += getRealDistance(pointBB,lastCoord); // This corresponds to the parameter called length in output file
		}else {
			return false;
		}
				
		/**
		 * Recalculating the skeleton results
		 */		
		arcLength = new double [sklPointList.size()];
		profileC2 = new double [sklPointList.size()];
		profileC3 = new double [sklPointList.size()];
		profileC2norm = new double [sklPointList.size()];
		profileC3norm = new double [sklPointList.size()];
							
		arcLength [0] = 0.0;
		for(int i = 0; i < sklPointList.size(); i++){				
			if(i!=0){
				arcLength [i] = arcLength [i-1] + getDistance(sklPointList.get(i),sklPointList.get(i-1));					
			}
//				progress.notifyMessage("x	"+ sklPointList.get(i).x + "	y	" + sklPointList.get(i).y + "	z	" + sklPointList.get(i).z 
//					+ "	al	" + i + ":	" + arcLength [i], ProgressReporter.LOG);
			
			if(measureC2){
				profileC2 [i] = this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channel2);
//					progress.notifyMessage("C2: " + profileC2[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				if(!Double.isNaN(profileC2 [i])){
					profileC2norm [i] = profileC2 [i] / this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channelReconstruction);						
				}
//					progress.notifyMessage("C2: " + profileC2[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				
			}
			if(measureC3){
				profileC3 [i] = this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channel3);
//					progress.notifyMessage("C3: " + profileC3[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
				if(!Double.isNaN(profileC3 [i])){
					profileC3norm [i] = profileC3 [i] / this.getInterpolatedIntensity2D(imp, sklPointList.get(i), channelReconstruction);
				}
//					progress.notifyMessage("C3: " + profileC3[i] + "; imp " + imp.getCalibration().pixelWidth 
//							+ " - " + imp.getCalibration().pixelHeight + " - " + imp.getCalibration().pixelDepth, ProgressReporter.LOG);
			}
		}
				
		orientationVector [0] = sklPointList.get(sklPointList.size()-1).x - sklPointList.get(0).x;
		orientationVector [1] = sklPointList.get(sklPointList.size()-1).y - sklPointList.get(0).y;
		orientationVector [2] = sklPointList.get(sklPointList.size()-1).z - sklPointList.get(0).z;
		
		//arcLength / eucledian distance of first to last point
		bendingIndex = arcLength[arcLength.length-1] 
				/ Math.sqrt(Math.pow(orientationVector [0], 2.0) + Math.pow(orientationVector [1], 2.0) + Math.pow(orientationVector [2], 2.0));
		
		return true;
	}
	
	
	/**
	 * @return a double array containing the x,y,z,t coordinate in of the first length/profile/skeleton point stored 
	 * x,y,z will be in metric units (e.g. micron)
	 * t will be in frames (integer)
	 * 
	 * New in CiliaQ v0.2.0
	 */
	public double [] getFirstSkeletonCoordinate() {
		return new double [] {sklPointList.get(0).x,sklPointList.get(0).y,sklPointList.get(0).z,t};
	}

	/**
	 * @return a double array containing the x,y,z,t coordinate of the last length/profile/skeleton point stored  
	 * x,y,z will be in metric units (e.g. micron)
	 * t will be in frames (integer)
	 * 
	 * New in CiliaQ v0.2.0
	 */
	public double [] getLastSkeletonCoordinate() {
		return new double [] {sklPointList.get((sklPointList.size()-1)).x,sklPointList.get((sklPointList.size()-1)).y,sklPointList.get((sklPointList.size()-1)).z,t};
	}
	
	/**
	 * @return first array dimension: points; 
	 * second array dimension: 0 = x, 1 = y, 2 = z
	 * */
	public double [][] getSkeletonPointsForOriginalImage (){
		double [][] output = new double [sklPointList.size()][3];
		for(int i = 0; i < sklPointList.size(); i++){
			output [i][0] = sklPointList.get(i).x;
			output [i][1] = sklPointList.get(i).y;
			output [i][2] = sklPointList.get(i).z;
		}
		return output;
	}
	
	/**
	 * @return the first and the last skeleton point (first array dimension; second: 0 = x, 1 = y, 2 = z, calibrated as
	 * in getSkeletonPointsForOriginalImage), or null if the skeleton has no point.
	 * 
	 * New in v0.2.2 since the basal-body assignment reads the two ends only,
	 * without copying every point for each pair of a cilium and a basal body.
	 * */
	public double [][] getSkeletonEndsForOriginalImage (){
		if(sklPointList == null || sklPointList.isEmpty()){
			return null;
		}
		SklPoint first = sklPointList.get(0), last = sklPointList.get(sklPointList.size()-1);
		return new double [][] {{first.x, first.y, first.z}, {last.x, last.y, last.z}};
	}
	
	/**
	 * @return first array dimension: points; 
	 * second array dimension: 0 = x, 1 = y, 2 = z
	 * The values will be in voxel units and not in the calibrated units 
	 * */
	public int [][] getSkeletonPointsForOriginalImageInPixel (){
		int [][] output = new int [sklPointList.size()][3];
		for(int i = 0; i < sklPointList.size(); i++){
			output [i][0] = (int)Math.round(sklPointList.get(i).x / calibration);
			output [i][1] = (int)Math.round(sklPointList.get(i).y / calibration);
			output [i][2] = (int)Math.round(sklPointList.get(i).z / voxelDepth);
		}
		return output;
	}
	
	/**
	 * Determine the Intensity of the Ten Percent of voxels with Max Intensity
	 * */
	private void determineMaxTenPercentIntensityValues(boolean measureC2, boolean measureC3){
		double values [] = getColumnOf2DArray(points, 3);
		maxTenPercentCiliumIntensity = getMaxTenPercent(values);
		if(measureC2){
			values = getColumnOf2DArray(points, 5);
			maxTenPercentC2Intensity = getMaxTenPercent(values);
		}
		if(measureC3){
			values = getColumnOf2DArray(points, 6);
			maxTenPercentC3Intensity = getMaxTenPercent(values);
		}		
		values = null;
	}	
	
	/**  
	 *  Maximum span: the largest Euclidean distance between any two voxel of this cilium,
	 *  in calibrated units (the 3D Feret diameter of the voxel-centre set).
	 *
	 *  The farthest pair lies on corners of the object's convex hull. Each corner is the first or the last voxel of
	 *  its row in x (same y and z) and a corner of the convex hull of its plane. So per plane, the row ends are
	 *  reduced to the corners of their convex hull (ImageJ's FloatPolygon.getConvexHull), and only these corners
	 *  are compared in pairs.
	 *  
	 *  The convex-hull method was implemented for speed. Comparing all voxels took 26 s for a ball of 113,081 voxels,
	 *  whereas this convex-hull-based implementation took below a second for a million voxels.
	 *
	 *  The bounding-box test skips corners that cannot beat the best pair: if the farthest corner of the object's
	 *  bounding box is no farther from corner i than the best pair already found, no partner j can beat it either.
	 *  This further speeds-up the process.
	 *
	 *	NEW in Version v0.2.2
	 *
	 *  @param ciliaPoints	the voxels of the cilium, in pixel coordinates	 *  
	 *  */
	private void calculateMaximumSpan(ArrayList<CellPoint> ciliaPoints){
		// Per plane (z) and row (y): the smallest and the largest x
		HashMap<Integer, HashMap<Integer, int []>> planes = new HashMap<Integer, HashMap<Integer, int []>>();
		for(CellPoint p : ciliaPoints){
			HashMap<Integer, int []> rows = planes.get(p.z);
			if(rows == null){
				rows = new HashMap<Integer, int []>();
				planes.put(p.z, rows);
			}
			int [] ends = rows.get(p.y);
			if(ends == null){
				rows.put(p.y, new int [] {p.x, p.x});
			}else{
				if(p.x < ends [0])	ends [0] = p.x;
				if(p.x > ends [1])	ends [1] = p.x;
			}
		}

		// Per plane: the corners of the convex hull of its row ends, calibrated as points [][]
		ArrayList<double []> corners = new ArrayList<double []>();
		for(Map.Entry<Integer, HashMap<Integer, int []>> plane : planes.entrySet()){
			float [] xs = new float [2 * plane.getValue().size()], ys = new float [xs.length];
			int n = 0;
			for(Map.Entry<Integer, int []> row : plane.getValue().entrySet()){
				int [] ends = row.getValue();
				xs [n] = ends [0];	ys [n] = row.getKey();	n++;
				if(ends [1] != ends [0]){
					xs [n] = ends [1];	ys [n] = row.getKey();	n++;
				}
			}
			FloatPolygon hull = new FloatPolygon(xs, ys, n);
			if(n >= 3) {
				hull = hull.getConvexHull();	// one or two points are their own corners
			}
			for(int k = 0; k < hull.npoints; k++){
				corners.add(new double [] {hull.xpoints [k] * calibration,
						hull.ypoints [k] * calibration,
						plane.getKey() * voxelDepth});
			}
		}

		double bestSq = 0.0;

		// Bounding box in calibrated units. xMin..zMax are in pixels, the corners are calibrated.
		double bx0 = xMin * calibration, bx1 = xMax * calibration;
		double by0 = yMin * calibration, by1 = yMax * calibration;
		double bz0 = zMin * voxelDepth,  bz1 = zMax * voxelDepth;

		for(int i = 0; i < corners.size(); i++){
			double xi = corners.get(i) [0], yi = corners.get(i) [1], zi = corners.get(i) [2];

			// Computes the distance to the farthest possible corner of the bounding box
			double bdx = Math.max(Math.abs(xi - bx0), Math.abs(xi - bx1));
			double bdy = Math.max(Math.abs(yi - by0), Math.abs(yi - by1));
			double bdz = Math.max(Math.abs(zi - bz0), Math.abs(zi - bz1));

			// skip calculation-intensive loop for distances that are too short for sure given distance to bounding box corner
			if(bdx*bdx + bdy*bdy + bdz*bdz <= bestSq) {
				continue;
			}

			for(int j = i+1; j < corners.size(); j++){
				double dx = xi - corners.get(j) [0];
				double dy = yi - corners.get(j) [1];
				double dz = zi - corners.get(j) [2];
				double sq = dx*dx + dy*dy + dz*dz;
				if(sq > bestSq) {
					bestSq = sq;
				}
			}
		}

		maximumSpan = Math.sqrt(bestSq);
	}

	
	/**
	 * @return List of SklPoints on the largest shortest path, sorted from the start to the end
	 * (x,y,z coordinates of the SklPoints are calibrated, so indicated in the calibration Unit)
	 * (Since v0.1.6 on, for simplicity, this command gives the coordinates matching to the original image - before it referred to the particle image coordinates)
	 * Switched from ProgressDialog to ProgressReporter in v0.2.2 for printing updates and errors
	 * */
	private ArrayList<SklPoint> getSortedList(ArrayList<Point>[] shortestPath, SkeletonResult sklRes, boolean measureBasalBody, int basalBodyC, ImagePlus imp,
			ProgressReporter progress, ImagePlus sklImp, double gXY, double gZ){
		if(shortestPath == null || shortestPath.length == 0){
			return null;
		}
		
		//find longest Skeleton
		int chosenShortestPath = 0;
		if(shortestPath.length!=1){
			double maxLength = 0.0;
			for(int i = 0; i < sklRes.getNumOfTrees(); i++){
				if(sklRes.getAverageBranchLength()[i]*sklRes.getBranches()[i] > maxLength){
					maxLength = sklRes.getAverageBranchLength()[i]*sklRes.getBranches()[i];
					chosenShortestPath = i;
				}
			}
		}
		
		if(shortestPath[chosenShortestPath].size() == 0){
			return null;
		}
		
		/*
		 * Fix in v0.2.2: the points in the path's own order (getPathInOrder). Before, the points were sorted greedily by the
		 * nearest remaining point. On heavily branched skeletons the path passes junction clusters of hundreds or thousands
		 * of voxels; the greedy sorting wandered through them and jumped back and forth, so the arc length, the bending index
		 * and the profiles were wrong (e.g. an arc length 5.8 times the cilia length).
		 */
		ArrayList<SklPoint> list = getPathInOrder(shortestPath[chosenShortestPath], sklRes.getListOfJunctionVoxels());			

		for(int i = 0; i < list.size(); i++){
			/*
			 * Remove modification by upscaling
			 * 
			 * ImageJ's bilinear upscaling samples the source at x/3 - 0.25, so a voxel's center lies a quarter pixel
			 * further in the upscaled image. In z too (Resizer.zScale resizes the xz planes the same way), unless the
			 * object lies in one plane: then the particle image is not upscaled in z. The z shift is removed only with
			 * a Gauss z sigma above 0: without the z blur the skeleton of the binary slab lies, on average, nearer the
			 * true z without the correction (measured on synthetic cilia images with 9 different voxel sizes).
			 */
			list.get(i).x = list.get(i).x / 3.0 - 0.25;
			list.get(i).y = list.get(i).y / 3.0 - 0.25;
			if(zMax - zMin != 0 && gZ > 0.0){
				list.get(i).z = list.get(i).z / 3.0 - 0.25;
			}else{
				list.get(i).z /= 3.0;
			}
			
			//Correct coordinates (remove extra added space in particle image)
			list.get(i).x += (xMin - 2 - (int) Math.round(gXY*2.5));
			list.get(i).y += (yMin - 2 - (int) Math.round(gXY*2.5));
			if(zMax - zMin == 0) {
				list.get(i).z += (zMin);		
			}else {
				list.get(i).z += (zMin - 1 - (int) Math.round(gZ*2.5));
			}
			
			//Calibrate coordinates
			list.get(i).x *= calibration;
			list.get(i).y *= calibration;
			list.get(i).z *= voxelDepth;			
		}
		
		SklPoint pFirst = new SklPoint(list.get(0));
		SklPoint pLast = new SklPoint(list.get(list.size()-1));
				
		if(measureBasalBody){
			/*
			 * Fix in V0.2.2: Self-scaling radius for the base-end decision.
			 *
			 * This is NOT a measurement -- it compares basal-stain intensity near each skeleton end
			 * to decide which end is the base, i.e. the orientation of the reported intensity
			 * profile. It stays internal rather than becoming a setting.
			 *
			 * With a fixed 1 micron radius, a cilium shorter than ~2 micron has the two spheres OVERLAP,
			 * so the comparison is noise and the base end is chosen effectively at random.
			 * On nanometre-calibrated data a 1 nm sphere at both ends measures nothing,
			 * with the same result. Either way the intensity profile can be reported BACKWARDS,
			 * with the transition zone at the wrong end.
			 *
			 * endDistance/4 guarantees separation: two spheres of radius d/4 centred at the ends
			 * leave d/2 between them. It only ever SHRINKS the radius -- the min caps it at the
			 * 1 micron base, so a 30 micron cilium still uses 1 micron, not 7.5.
			 *
			 * The floor is one xy pixel, deliberately `calibration` and not `voxelDepth`: spanning
			 * a pixel or two in xy is enough, whereas a voxelDepth-based floor would force 1 micron
			 * on anisotropic data with 1 micron slices.
			 */
			double baseRadius = tools.micronToImageUnit(cal, 1.0);
			double endDistance = Math.sqrt((pFirst.x - pLast.x) * (pFirst.x - pLast.x)
					+ (pFirst.y - pLast.y) * (pFirst.y - pLast.y)
					+ (pFirst.z - pLast.z) * (pFirst.z - pLast.z));
			double endRadius = Math.max(calibration, Math.min(baseRadius, endDistance / 4.0));

			
			/*
			 * get statistics for first point
			 * - method changed in v0.2.0 from 3.0 to 1.0 units (e.g., micron) distance
			 * - radius self-scaling up to 1.0 micron since v0.2.2
			 */
			double intensitySumStart = this.getIntensityWithinRadius(imp, basalBodyC, 
					pFirst.x, pFirst.y, pFirst.z, endRadius);
																
			/*
			 * get statistics for last point
			 * - method changed in v0.2.0 from 3.0 to 1.0 units (e.g., micron) distance
			 * - radius self-scaling up to 1.0 micron since v0.2.2
			 */
			double intensitySumEnd =  this.getIntensityWithinRadius(imp, basalBodyC, 
					pLast.x, pLast.y, pLast.z, endRadius);
			
			//if first point is actually last point reverse list
			if(intensitySumStart < intensitySumEnd){
				ArrayList <SklPoint> newList = new ArrayList <SklPoint>(list.size());
				//invert list
				for(int i = list.size()-1; i >= 0; i--){	
					newList.add(list.get(i));	
				}					
				newList.trimToSize();
				list.clear();
				list = newList;
			}				
		}			
		return list;
	}

	/**
	 * Returns the points of the cilium's longest shortest path in order, from one end to the other (upscaled voxel
	 * coordinates of the skeleton image).
	 *
	 * AnalyzeSkeleton_ lists the path branch by branch: the voxels of a branch in order, but at each junction (where
	 * branches meet) all voxels of the junction cluster, in no useful order. Since such a cluster can hold thousands of
	 * voxels on a branched skeleton, this method keeps the branch voxels as listed and replaces each cluster by the
	 * shortest route through it (getRouteThroughCluster). Each step of the list then goes to a neighbouring voxel.
	 *
	 * Until v0.2.1 the points were sorted by "nearest remaining point", which zigzagged through large clusters: on one
	 * extreme test image, one cilium's point list was 5.8 times as long as the cilium, with a bending index of 9.69
	 * instead of 1.66. Since the bending index, the centre-line intensities and the point file (_CQl.txt) build on this
	 * list, they are with this new function much improved for cilia on noisy, branched masks.
	 * 
	 * New in V0.2.2
	 *
	 * @param path		the longest shortest path from AnalyzeSkeleton_
	 * @param junctions	all junction voxels of the skeleton
	 */
	private ArrayList<SklPoint> getPathInOrder(ArrayList<Point> path, ArrayList<Point> junctions){
		// Using hashes for a quick check whether a path voxel is a junction voxel
		HashSet<Long> junctionKeys = new HashSet<Long>(junctions.size() * 2);
		
		for(int i = 0; i < junctions.size(); i++){
			junctionKeys.add(getVoxelKey(junctions.get(i).x, junctions.get(i).y, junctions.get(i).z));
		}
		
		ArrayList<SklPoint> list = new ArrayList<SklPoint>(path.size());
		int i = 0, j;
		while(i < path.size()){
			// j moves on over consecutive junction voxels
			j = i;
			while(j < path.size() && junctionKeys.contains(getVoxelKey(path.get(j).x, path.get(j).y, path.get(j).z))){
				j++;
			}
			if(j == i){
				// a branch or end voxel: kept as listed
				list.add(new SklPoint(path.get(i)));
				i++;
			}else{
				// voxels i to j-1 are one junction cluster (AnalyzeSkeleton_ groups touching junction voxels into one):
				// replaced by the route from the voxel before to the one after
				list.addAll(getRouteThroughCluster(path.subList(i, j),
						i > 0 ? path.get(i-1) : null, j < path.size() ? path.get(j) : null));
				i = j;
			}
		}
		list.trimToSize();
		return list;
	}
	
	/**
	 * Returns the shortest route through one junction cluster, as neighbouring voxels: from the cluster voxel nearest the
	 * path's voxel before the cluster to the one nearest the path's voxel after it. A step to one of the 26 neighbours
	 * counts 1, √2 or √3 voxels (straight, surface diagonal, space diagonal), so the route is the shortest in length, as a
	 * centre line would run.
	 *
	 * At the start or end of the path, the route is one voxel: the one nearest the path's next (or previous) voxel. So a
	 * path that starts in a junction cluster (e.g. at a loop or in a tiny object) starts there.
	 *
	 * New in V0.2.2
	 *
	 * @param cluster	the voxels of the junction cluster, as listed in the path
	 * @param before	the path's voxel before the cluster (null at the start of the path)
	 * @param after		the path's voxel after the cluster (null at the end of the path)
	 * */
	private ArrayList<SklPoint> getRouteThroughCluster(List<Point> cluster, Point before, Point after){
		int n = cluster.size();
		int a = getNearestVoxel(cluster, before != null ? before : after);
		int b = getNearestVoxel(cluster, after != null ? after : before);
		
		// voxel key -> index in cluster, to find a voxel's neighbours in the cluster
		HashMap<Long,Integer> index = new HashMap<Long,Integer>(n * 2);
		
		for(int k = 0; k < n; k++){
			index.put(getVoxelKey(cluster.get(k).x, cluster.get(k).y, cluster.get(k).z), k);
		}
		double dist [] = new double [n];	// shortest distance from a found so far
		int previous [] = new int [n];		// the voxel that distance came from (-1: none)
		Arrays.fill(dist, Double.POSITIVE_INFINITY);
		Arrays.fill(previous, -1);
		
		// Dijkstra from a to b. Queue entries: {distance, voxel index}, nearest first; ties broken by the index, so the
		// same image always gives the same route
		PriorityQueue<double[]> queue = new PriorityQueue<double[]>(11,
				(p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[1], q[1]));
		dist [a] = 0.0;
		queue.add(new double[]{0.0, a});
		while(!queue.isEmpty()){
			double [] top = queue.poll();
			int u = (int) top[1];
			if(top[0] > dist [u]) {
				// queued again later with a shorter distance: this entry is outdated
				continue;
			}
			if(u == b) {
				// the exit is reached by its shortest route
				break;
			}
			Point pu = cluster.get(u);
			for(int dx = -1; dx <= 1; dx++){
				for(int dy = -1; dy <= 1; dy++){
					for(int dz = -1; dz <= 1; dz++){
						Integer v = index.get(getVoxelKey(pu.x + dx, pu.y + dy, pu.z + dz));
						if(v == null || v == u)	continue;
						double d = dist [u] + Math.sqrt(dx * dx + dy * dy + dz * dz);
						if(d < dist [v]){
							dist [v] = d;
							previous [v] = u;
							queue.add(new double[]{d, v});
						}
					}
				}
			}
		}
		
		// the route, followed back from b to a, then reversed
		ArrayList<SklPoint> route = new ArrayList<SklPoint>();
		for(int v = b; v != -1; v = previous [v]){
			// b not reached (the voxels are not connected; never seen on the regression images): entry and exit only
			route.add(new SklPoint(cluster.get(v)));
		}
		if(b != a && previous [b] == -1){
			// b not reached (the cluster is not connected): its two ends
			route.add(new SklPoint(cluster.get(a)));
		}
		Collections.reverse(route);
		return route;
	}
	
	/**
	 * @return the index of the voxel in @param voxels nearest to @param p, or the first voxel if p is null
	 * 
	 * New in V0.2.2
	 * */
	private int getNearestVoxel(List<Point> voxels, Point p){
		int nearest = 0;
		if(p == null) {
			// only if the whole path is one junction cluster: its first voxel
			return nearest;
		}
		double d, minD = Double.POSITIVE_INFINITY;
		for(int k = 0; k < voxels.size(); k++){
			// squared distance: the square root would not change which voxel is nearest
			d = Math.pow(voxels.get(k).x - p.x, 2.0) + Math.pow(voxels.get(k).y - p.y, 2.0) + Math.pow(voxels.get(k).z - p.z, 2.0);
			if(d < minD){
				minD = d;
				nearest = k;
			}
		}
		return nearest;
	}
	
	/**
	 * One number per voxel, to look voxels up in a HashSet or HashMap (the skeleton's Point has no hashCode). Each
	 * coordinate takes 21 bits. Since the upscaled skeleton image is typically far smaller than 2,097,152 voxels
	 * per side, two voxels practically never share a key.
	 * 
	 * New in V0.2.2
	 * */
	private static long getVoxelKey(int x, int y, int z){
		// a neighbour outside the image (coordinate -1) maps to 2,097,151, where no voxel lies, so it is not found
		return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (long) (z & 0x1FFFFF);
	}
	
	/**
	 * @return 3D distance between two SklPoints with coordinates (x,y,z)
	 * @param p, SklPoint 1 (integer values for x,y,z)
	 * @param q, SklPoint 2	(integer values for x,y,z)
	 * */
	private double getDistance(SklPoint p, SklPoint q) {
		return Math.sqrt(Math.pow(p.x-q.x,2.0)+Math.pow(p.y-q.y,2.0)+Math.pow(p.z-q.z,2.0));
	}
		
	/**
	 * @return an intensity profile along the cilium with a defined spatial resolution
	 * @param channel (int, either 2 or 3)
	 * @param resolution (double, in micron)
	 * @param normalized (intensity FC normalized to the reconstruction channel)
	 * */
	public double [] getIntensityProfile(int channel, double resolution, boolean normalized){
		if(foundSkl == 0 || sklPointList == null){
			return null;
		}
		int arrayLength = 1+(int)Math.round(arcLength[arcLength.length-1]/resolution);
//		IJ.log("al " + arrayLength);
		double [] profile = new double [arrayLength];
		double [] counter = new double [arrayLength];
		Arrays.fill(profile, 0.0);
		Arrays.fill(counter, 0.0);
		
//		IJ.log("profl " + profile.length);
//		IJ.log("arcL old " + arcLength.length);
		for(int i = 0; i < arcLength.length; i++){
			int newI = (int)(arcLength[i]/resolution);
			double dist = (arcLength[i]/resolution) - ((double)((int)(arcLength[i]/resolution)));
			
			if(channel == 2){
//				IJ.log("pc2 " + profileC2.length);
				if(normalized){
					profile [newI] += profileC2norm [i] * (1-dist);
					counter [newI] += (1-dist);
					if(newI != arrayLength-1){
						profile [newI+1] += profileC2norm [i] * dist;
						counter [newI+1] += dist;
					}
				}else{
					profile [newI] += profileC2 [i] * (1-dist);
					counter [newI] += (1-dist);
					if(newI != arrayLength-1){
						profile [newI+1] += profileC2 [i] * dist;
						counter [newI+1] += dist;
					}
				}					
			}else if (channel == 3){
				if(normalized){
					profile [newI] += profileC3norm [i] * (1-dist);
					counter [newI] += (1-dist);
					if(newI != arrayLength-1){
						profile [newI+1] += profileC3norm [i] * dist;
						counter [newI+1] += dist;
					}
				}else{
					profile [newI] += profileC3 [i] * (1-dist);
					counter [newI] += (1-dist);
					if(newI != arrayLength-1){
						profile [newI+1] += profileC3 [i] * dist;
						counter [newI+1] += dist;
					}
				}
			}else{
				IJ.log("ERROR: Profile incorrectly returned...");
				return null;
			}				
		}
		
		for(int i = 0; i < profile.length; i++){
			if(counter[i] != 0.0){
				profile [i] /= counter[i];
			}		
//			IJ.log("profile " + i + ": " + profile [i]);
		}
		
		return profile;
	}
	
	private double getInterpolatedIntensity2D (ImagePlus imp, SklPoint p, int channel){
			if(channel>imp.getNChannels())	return -1.0;
			
			double x = (p.x / imp.getCalibration().pixelWidth);
			double y = (p.y / imp.getCalibration().pixelHeight);

			/*
			 * A skeleton point of a cilium at the image border can lie outside the image
			 * (the skeleton of the blurred mask reaches into the margin): thus we take
			 * the nearest edge pixel, since (int) rounds toward 0
			 */			
			x = Math.max(0.0, Math.min(imp.getWidth() - 1, x));
			y = Math.max(0.0, Math.min(imp.getHeight() - 1, y));
			
			int z = imp.getStackIndex(channel, (int)Math.round(p.z / imp.getCalibration().pixelDepth)+1,t+1)-1;
			double intensity = 0.0;
			double leftComponent = 1-(x-(int)x), topComponent = 1-(y-(int)y);
			try{
				intensity += imp.getStack().getVoxel((int)x,(int)y,z) * leftComponent * topComponent;		//top left pixel
//				progress.notifyMessage("i1 " + intensity + " "
//						+ " + " + imp.getStack().getVoxel((int)x,(int)y,z)
//						+ "weight " + (leftComponent * topComponent), ProgressReporter.LOG);
				intensity += imp.getStack().getVoxel((int)x+1,(int)y,z) * (1.0-leftComponent) * topComponent;	//top right pixel
//				progress.notifyMessage("i2 " + intensity 
//						+ " + " + imp.getStack().getVoxel((int)x+1,(int)y,z)
//						+ " weight " + ((1.0-leftComponent) * topComponent), ProgressReporter.LOG);
				intensity += imp.getStack().getVoxel((int)x,(int)y+1,z) * leftComponent * (1.0-topComponent);	//bottom left pixel
//				progress.notifyMessage("i3 " + intensity 
//						+ " + " + imp.getStack().getVoxel((int)x,(int)y+1,z)
//						+ " weight " + (leftComponent * (1.0-topComponent)), ProgressReporter.LOG);
				intensity += imp.getStack().getVoxel((int)x+1,(int)y+1,z) * (1.0-leftComponent) * (1.0-topComponent);	//bottom right pixel
//				progress.notifyMessage("i4 " + intensity 
//						+ " + " + imp.getStack().getVoxel((int)x+1,(int)y+1,z)
//						+ " weight " + ((1.0-leftComponent) * (1.0-topComponent)), ProgressReporter.LOG);
			}catch (Exception e) {
//				progress.notifyMessage("Alternative voxel acquisition", ProgressReporter.LOG);
				try{
					intensity = imp.getStack().getVoxel((int)Math.round(x),(int)Math.round(y),z);
				}catch(Exception e2){
					try{
						if((int)Math.round(x)>= imp.getWidth()-1){
							intensity = imp.getStack().getVoxel((int)Math.round(x)-1,(int)Math.round(y),z);
						}else if((int)Math.round(x)<=0){
							intensity = imp.getStack().getVoxel((int)Math.round(x)+1,(int)Math.round(y),z);
						}else if((int)Math.round(y)>= imp.getHeight()-1){
							intensity = imp.getStack().getVoxel((int)Math.round(x),(int)Math.round(y)-1,z);
						}else if((int)Math.round(y)<=0){
							intensity = imp.getStack().getVoxel((int)Math.round(x),(int)Math.round(y)+1,z);						
						}else{
							intensity = Double.NaN;
						}
					}catch(Exception e3){
						intensity = Double.NaN;
					}					
				}
				
			}	
//			progress.notifyMessage("Comp " + leftComponent + " " + topComponent, ProgressReporter.LOG);
//			progress.notifyMessage("sum " + (leftComponent * topComponent+(1.0-leftComponent) * topComponent+leftComponent * (1.0-topComponent)+(1.0-leftComponent) * (1.0-topComponent)), ProgressReporter.LOG);
//			progress.notifyMessage("intensity " + intensity, ProgressReporter.LOG);
			return intensity;	
		}
	
	/**
	 * Create Image in non-timelapse mode
	 * */
	public ImagePlus getCiliumImp(double intensityThresholds [], int channelC2, int channelC3){
		int width = xMax - xMin + 1 + 4,
			height = yMax - yMin + 1 + 4,
			slices = zMax - zMin + 1 + 2;
		int xCorr = xMin,
			yCorr = yMin,
			zCorr = zMin;
		
		double maxValue = Math.pow(2.0,bitDepth);
		
		int nrOfChannels = 4;
		
		ImagePlus imp = IJ.createHyperStack("Cilium Image", width, height, nrOfChannels, slices, 1, bitDepth);
		imp.setCalibration(cal);
		imp.getCalibration().xOrigin = xCorr-2;
		imp.getCalibration().yOrigin = yCorr-2;
		imp.getCalibration().zOrigin = zCorr-1;
		imp.setDisplayMode(IJ.COMPOSITE);
		
		//draw cilium
		for(int i = 0; i < voxels; i++){
			//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]
			imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
					(int)Math.round(points [i][1] / calibration)+2-yCorr, 
					imp.getStackIndex(1,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1,	//getStackIndex(int channel,int slice,int frame);
					points [i][3]);
		}
		imp.setC(1);	
		IJ.run(imp, "Cyan", "");
		tools.autoscaleDisplayRange(imp, 0.99);
		
		//draw skeleton
		if(foundSkl != 0 && sklPointList != null){
			for(int i = 0; i < sklPointList.size(); i++){
				imp.getStack().setVoxel((int)Math.round(sklPointList.get(i).x / calibration)+2-xCorr,
						(int)Math.round(sklPointList.get(i).y / calibration)+2-yCorr, 
						imp.getStackIndex(2,(int)Math.round(sklPointList.get(i).z / voxelDepth)+1-zCorr+1,1)-1,
						maxValue);
//				IJ.log("p" + sklPointList.get(i).x / calibration + "-" + sklPointList.get(i).y / calibration + "-" + sklPointList.get(i).z / voxelDepth);
			}
			imp.setC(2);	
			IJ.run(imp, "Grays", "");
			tools.autoscaleDisplayRange(imp, 0.99);
		}
		
		int cIndex = 3;
		if(minC2Intensity != Double.POSITIVE_INFINITY){
			for(int i = 0; i < voxels; i++){
				//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]
				imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
						(int)Math.round(points [i][1] / calibration)+2-yCorr, 
						imp.getStackIndex(cIndex,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1,	//getStackIndex(int channel,int slice,int frame);
						points [i][5]);
			}
			imp.setC(cIndex);	
			IJ.run(imp, "Green", "");
			tools.autoscaleDisplayRange(imp, 0.99);
		}
		
		cIndex = 4;
		if(minC3Intensity != Double.POSITIVE_INFINITY){
			for(int i = 0; i < voxels; i++){
				//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]	
				int z = imp.getStackIndex(cIndex,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1;	//getStackIndex(int channel,int slice,int frame);
				imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
						(int)Math.round(points [i][1] / calibration)+2-yCorr, z, points [i][6]);
			}
			imp.setC(cIndex);	
			IJ.run(imp, "Red", "");
			tools.autoscaleDisplayRange(imp, 0.99);
			cIndex++;
		}		
		
		//Possible colors
//			IJ.run(imp, "Red", "");
//			IJ.run(imp, "Green", "");
//			IJ.run(imp, "Blue", "");
//			IJ.run(imp, "Cyan", "");
//			IJ.run(imp, "Magenta", "");
//			IJ.run(imp, "Yellow", "");
//			IJ.run(imp, "Grays", "");
									
		String active = "11";
		for(int i = 3; i < cIndex; i++){
			active += "1";
		}
		imp.setActiveChannels(active);	//display all channels		
		return imp;
	}
	
	private static double getMaxTenPercent(double [] list){
		if(list.length == 0){
			// New in V0.2.2: no voxels = genuinely undefined, fmt6 emits an empty cell
			return Double.NaN;
		}
		
		double [] array = Arrays.copyOf(list, list.length);
		Arrays.sort(array);
		/*	New in V0.2.2:
		 *	For a 1-voxel object length/10 rounds to 0, so startIndex was length-0 = 1 and endIndex
		 *	was 0. getAverageOfRange then loops `for(x = 1; x <= 0)` -- never executing -- and returns
		 *	0.0 / (0 - 1 + 1) = 0.0/0.0 = NaN. Java 8's DecimalFormat renders that as U+FFFD, which is
		 *	invisible on a modern JDK and unparseable as a number.
		 */
		int count = Math.max(1, (int)Math.round(list.length/10.0));
		double maxTenPercent = getAverageOfRange(array, list.length-count, list.length-1);
		array = null;
		return maxTenPercent;
	}
	
	private static double getAverageOfRange(double [] values, int startIndex, int endIndex){
		double average = 0.0;	
		for(int x = startIndex; x <= endIndex; x++){
			average += values [x];
		}	
		return (average / (double)(endIndex-startIndex+1));		
	}
	
	private static double [] getColumnOf2DArray (double [][] array, int column){
		double [] colArray = new double [array.length];
		for(int i = 0; i < array.length; i++){
			colArray [i] = array [i][column];
		}
		return colArray;
	}
	
	/**
	 * Create Image
	 * used from 23.04.2019 in time-lapse mode
	 * */
	public ImagePlus getCiliumImpForTimelapse(double intensityThresholds [], int channelC2, int channelC3, 
			int xMaxT, int xMinT, int yMaxT, int yMinT, int zMaxT, int zMinT, ProgressReporter progress){
		int width = xMaxT - xMinT + 1 + 4,
			height = yMaxT - yMinT + 1 + 4,
			slices = zMaxT - zMinT + 1 + 2;
		int xCorr = xMinT,
			yCorr = yMinT,
			zCorr = zMinT;
		
//			int xCorrSkl = xMin - xMinT,
//				yCorrSkl = yMin - yMinT,
//				zCorrSkl = zMin - zMinT;
//			progress.notifyMessage("LOG: Corrections for Skeleton: t " + t + " x " + xCorrSkl + " y" + yCorrSkl + " z" + zCorrSkl, ProgressReporter.LOG);
		
		double maxValue = Math.pow(2.0,bitDepth);
		if(bitDepth==16) maxValue = Math.pow(2.0,12.0);
		
		int nrOfChannels = 4;
		
		ImagePlus imp = IJ.createHyperStack("Cilium Image", width, height, nrOfChannels, slices, 1, bitDepth);
		imp.setCalibration(cal);
		imp.getCalibration().xOrigin = xCorr-2;
		imp.getCalibration().yOrigin = yCorr-2;
		imp.getCalibration().zOrigin = zCorr-1;
		imp.setDisplayMode(IJ.COMPOSITE);
		
		//draw cilium
		for(int i = 0; i < voxels; i++){
			//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]
			imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
					(int)Math.round(points [i][1] / calibration)+2-yCorr, 
					imp.getStackIndex(1,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1,		//getStackIndex(int channel,int slice,int frame);
					points [i][3]);
		}
		imp.setC(1);	
		IJ.run(imp, "Cyan", "");
		tools.autoscaleDisplayRange(imp, 0.99);
		
		//draw skeleton
		if(foundSkl != 0 && sklPointList != null){
			for(int i = 0; i < sklPointList.size(); i++){
				imp.getStack().setVoxel((int)Math.round(sklPointList.get(i).x / calibration)+2-xCorr,
						(int)Math.round(sklPointList.get(i).y / calibration)+2-yCorr, 
						imp.getStackIndex(2,(int)Math.round(sklPointList.get(i).z / voxelDepth)+1-zCorr+1,1)-1, 	//getStackIndex(int channel,int slice,int frame);
						maxValue);				
			}				
		}
		imp.setC(2);	
		IJ.run(imp, "Grays", "");
		imp.setDisplayRange(0, maxValue);
		
		int cIndex = 3;
		if(minC2Intensity != Double.POSITIVE_INFINITY){
			for(int i = 0; i < voxels; i++){
				//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]	
				int z = imp.getStackIndex(cIndex,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1;	//getStackIndex(int channel,int slice,int frame);
				imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
						(int)Math.round(points [i][1] / calibration)+2-yCorr, z, points [i][5]);
			}
			imp.setC(cIndex);	
			IJ.run(imp, "Green", "");
			tools.autoscaleDisplayRange(imp, 0.99);
		}
		
		cIndex = 4;			
		if(minC3Intensity != Double.POSITIVE_INFINITY){
			for(int i = 0; i < voxels; i++){
				//[pointID][0=x,1=y,2=z,3=intensity,4=surface, 5=coveredSurface, 6 = coloc (if so 1, else 0)]	
				int z = imp.getStackIndex(cIndex,(int)Math.round(points [i][2] / voxelDepth)+1-zCorr+1,1)-1;	//getStackIndex(int channel,int slice,int frame);
				imp.getStack().setVoxel((int)Math.round(points [i][0] / calibration)+2-xCorr,
						(int)Math.round(points [i][1] / calibration)+2-yCorr, z, points [i][6]);
			}
			imp.setC(cIndex);	
			IJ.run(imp, "Red", "");
			//Possible colors
//			IJ.run(imp, "Red", "");
//			IJ.run(imp, "Green", "");
//			IJ.run(imp, "Blue", "");
//			IJ.run(imp, "Cyan", "");
//			IJ.run(imp, "Magenta", "");
//			IJ.run(imp, "Yellow", "");
//			IJ.run(imp, "Grays", "");
			tools.autoscaleDisplayRange(imp, 0.99);
		}								
									
		String active = "11";
		for(int i = 3; i < cIndex; i++){
			active += "1";
		}
		imp.setActiveChannels(active);	//display all channels		
		return imp;
	}
	
	/**
	 * @return 3D distance between two points with coordinates (x,y,z)
	 * @param p, Uncalibrated3DPoint (double values for x,y,z, in unit voxel / px)
	 * @param q, a double array with the metric coordinates (e.g. in micron) in order x,y,z
	 * */
	private double getDistanceInPx(Uncalibrated3DPoint p, double q []) {
		return Math.sqrt(Math.pow(p.x-(int)Math.round(q[0] / calibration),2.0)+Math.pow(p.y-(int)Math.round(q[1] / calibration),2.0)+Math.pow(p.z-(int)Math.round(q[2] / voxelDepth),2.0));
	}
	
	/**
	 * @return 3D distance between two points with coordinates (x,y,z) in metric unit
	 * @param p, Uncalibrated3DPoint (double values for x,y,z, not calibrated = in voxel / pixel)
	 * @param q, a double array with the metric coordinates (e.g. in micron) in order x,y,z
	 * */
	private double getRealDistance(Uncalibrated3DPoint p, double q []) {
		return Math.sqrt(Math.pow(p.x*calibration-q[0],2.0)+Math.pow(p.y*calibration-q[1],2.0)+Math.pow(p.z*voxelDepth-q[2],2.0));
	}
				
//	private double getDistance(ciliaQ_skeleton_analysis.Point p, ciliaQ_skeleton_analysis.Point q) {
//		return Math.sqrt(Math.pow(p.x-q.x,2.0)+Math.pow(p.y-q.y,2.0)+Math.pow(p.z-q.z,2.0));
//	}	

	/**
	 * The calibration of the 3x upscaled image of an image without calibration: a third of the pixel size (and of the
	 * voxel depth, unless flat). ScalerJNH, like ImageJ's Scaler, divides the pixel size only for a calibrated image, so
	 * an image without calibration kept 1 per pixel: its skeleton lengths came out 3x too long and the first skeleton
	 * point at three times its position (issue #15). A calibrated image is left as the scaler set it.
	 *
	 * New in v0.2.2
	 */
	private void setUpscaledCalibration(ImagePlus up, boolean flat){
		if(up.getCalibration().scaled()) {
			return;	// calibrated: the scaler divided the pixel size already
		}
		Calibration c = up.getCalibration().copy();
		c.pixelWidth = calibration / 3.0;
		c.pixelHeight = calibration / 3.0;
		c.pixelDepth = flat ? voxelDepth : voxelDepth / 3.0;
		up.setCalibration(c);
	}

	/**
	 * Check: Does the basal-body measurement radius (1 micron in the image's unit) span fewer than 2 voxels on the finest axis?
	 * Then the sphere holds almost nothing and the basal-body intensities are noise: on nanometre data, and on images
	 * without calibration, where the physical size is unknown. It depends only on the calibration, so CiliaQMain
	 * notifies it once per image.
	 */
	static boolean bbRadiusTooSmall(Calibration cal){
		return tools.micronToImageUnit(cal, 1.0) < 2.0 * Math.min(cal.pixelWidth, cal.pixelDepth);
	}
}

