package ciliaQ_jnh;
/** ===============================================================================
 * CiliaQ, a plugin for imagej - Version 0.2.2
 * 
 * Copyright (C) 2017-2019 Jan Niklas Hansen
 * First version: June 30, 2017  
 * This Version: August 24, 2026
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

import java.util.ArrayList;
import ij.IJ;
import ij.ImagePlus;
import ij.measure.Calibration;

class TimelapseCilium{
	boolean excluded = false;
	boolean ciliumAvailable = false;
	boolean bbAvailable = false;
	
	Calibration cal;
	double calibration, voxelDepth, frameRate;
	int bitDepth, frames;
		
	ArrayList<Cilium> cilia;
	
	double xCAvg = 0.0, yCAvg = 0.0, zCAvg = 0.0;
		
	int xMin = Integer.MAX_VALUE,
		yMin = Integer.MAX_VALUE,
		zMin = Integer.MAX_VALUE,
		xMax = 0,
		yMax = 0,
		zMax = 0;
	
	double voxelsAvg = 0.0, 
		surfaceVoxelsAvg = 0.0,
		volumeAvg = 0.0,
		surfaceAvg = 0.0,
		sphereRadiusAvg = 0.0,
		shapeComplexityAvg = 0.0,
		maximumSpanAvg = 0.0;		// Implemented in v0.2.2
	
	double colocalizedVolumeC2Avg = 0.0,
			colocalizedFractionC2Avg = 0.0,
			colocalizedVolumeC3Avg = 0.0,
			colocalizedFractionC3Avg = 0.0,
			
			colocalizedCompToBGVolumeC2Avg = 0.0,
			colocalizedCompToBGFractionC2Avg = 0.0,
			colocalizedCompToBGVolumeC3Avg = 0.0,
			colocalizedCompToBGFractionC3Avg = 0.0,
					
			maxCiliumIntensityAvg = 0.0,
			maxTenPercentCiliumIntensityAvg = 0.0,
			minCiliumIntensityAvg = 0.0,
			averageCiliumIntensityAvg = 0.0,
			SDCiliumIntensityAvg = 0.0,
			
			maxC2IntensityAvg = 0.0,
			maxTenPercentC2IntensityAvg = 0.0,
			minC2IntensityAvg = 0.0,
			averageC2IntensityAvg = 0.0,
			SDC2IntensityAvg = 0.0,
					
			maxC3IntensityAvg = 0.0,
			maxTenPercentC3IntensityAvg = 0.0,
			minC3IntensityAvg = 0.0,
			averageC3IntensityAvg = 0.0,
			SDC3IntensityAvg = 0.0,
			
			foundSklAvg = 0.0,
			branchesAvg = 0.0,
			treeLengthAvg = 0.0,
			largestShortestPathOfLargestAvg = 0.0,
			bendingIndexAvg = 0.0;
	double [] orientationVectorAvg = {0.0, 0.0, 0.0};
	
	//Basal Body parameters (if applicable)
	double bbXAvg = 0.0, bbYAvg = 0.0, bbZAvg = 0.0;
	double bbCenterIntensityC2Avg = 0.0, bbCenterIntensityC3Avg = 0.0;
	double bbIntensityRadius1C2Avg = 0.0, bbIntensityRadius1C3Avg = 0.0;
	double bbIntensityRadius2C2Avg = 0.0, bbIntensityRadius2C3Avg = 0.0;
	
	public boolean sklAvailableInAllFrames = true;

	/**	New in v0.2.2: the frames each average rests on (computeBBParameters): with a cilium (volume, intensities),
	 *	with a cilium skeleton (skeleton values), with a basal body (basal-body values). */
	public int framesWithCilium = 0, framesWithSkeleton = 0, framesWithBB = 0;
	
	/**	New in v0.2.2: the gap for the skeleton bridges of the per-frame cilia (Cilium.bridgeSkeletonPieces). */
	double skeletonBridgeGap = 0.0;
	/**	The arc length the skeleton paths of the per-frame cilia are smoothed over (Cilium.smoothPath); 0 = none. */
	double skeletonSmoothing = 0.0;
	
	public TimelapseCilium(ArrayList<CellPoint> ciliaPoints, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, boolean measureBasalBody, int channelBasalBody,
			int channelReconstruction, double gXY, double gZ, double intensityThresholds [], ProgressReporter progress,
			boolean skeletonize, boolean segmentedBB){
		this(ciliaPoints, imp, measureC2, channel2, measureC3, channel3, measureBasalBody, channelBasalBody,
				channelReconstruction, gXY, gZ, intensityThresholds, progress, skeletonize, segmentedBB,
				0.0, 0.0);
	}

	/**	New in v0.2.2: as above, with the gap for skeleton bridges and the arc length the skeleton paths are smoothed over
	 *	(calibrated unit; 0 = none). */
	public TimelapseCilium(ArrayList<CellPoint> ciliaPoints, ImagePlus imp,
			boolean measureC2, int channel2, boolean measureC3, int channel3, boolean measureBasalBody, int channelBasalBody,
			int channelReconstruction, double gXY, double gZ, double intensityThresholds [], ProgressReporter progress,
			boolean skeletonize, boolean segmentedBB,
			double skeletonBridgeGap, double skeletonSmoothing){
		this.skeletonBridgeGap = skeletonBridgeGap;
		this.skeletonSmoothing = skeletonSmoothing;
		
		bitDepth = imp.getBitDepth();
		cal = imp.getCalibration().copy();
		
		calibration = cal.pixelWidth; 
		voxelDepth = cal.pixelDepth;
		frameRate = cal.fps;
		frames = imp.getNFrames();
		{
			ArrayList<ArrayList<CellPoint>> kineticList = new ArrayList<ArrayList<CellPoint>>(imp.getNFrames());
			for(int t = 0; t < imp.getNFrames(); t++){
				kineticList.add(new ArrayList<CellPoint>((int)Math.round((double)ciliaPoints.size()/((double)imp.getNFrames()/2.0))));
			}
			for(int p = ciliaPoints.size()-1; p >= 0; p--){
				kineticList.get(ciliaPoints.get(p).t).add(ciliaPoints.get(p));
			}
			for(int t = 0; t < imp.getNFrames(); t++){
				progress.updateBarText("Timepoint generated in timelapse cilium: " 
					+ (t+1) + "/" + imp.getNFrames() + ": " + kineticList.get(t).size() + " points");
			}
			cilia = new ArrayList<Cilium>(imp.getNFrames());
		
			for(int t = 0; t < imp.getNFrames(); t++){
				kineticList.get(t).trimToSize();
				if(kineticList.get(t).size()==0){
					continue;
				}
				
				cilia.add(new Cilium(kineticList.get(t), imp,
						measureC2, channel2, measureC3, channel3, measureBasalBody,
						channelBasalBody, channelReconstruction,
						gXY, gZ, intensityThresholds, progress,
						skeletonize, skeletonBridgeGap, skeletonSmoothing));
			}
			
			accumulateAveragesFromCilia();
					
			kineticList.clear();
			kineticList = null;
		}
	}
	
	/**
	 * Build a TimelapseCilium from an already time-ordered list of per-frame Cilium objects
	 * (one Cilium per frame in which the tracked cilium appears). Used by the
	 * linear-assignment frame-to-frame tracking mode.
	 * New in v0.2.2
	 * @param perFrameCilia: time-ordered list of Cilium objects (each single-frame)
	 * @param imp: the analyzed image
	 * @param measureC2: inherited settings from CiliaQMain
	 * @param measureC3: inherited settings from CiliaQMain
	 * @param skeletonize: inherited settings from CiliaQMain
	 * @param progress: ProgressReporter for printing messages
	 */
	public TimelapseCilium(ArrayList<Cilium> perFrameCilia, ImagePlus imp,
			boolean measureC2, boolean measureC3, boolean skeletonize,
			ProgressReporter progress){
		
		bitDepth = imp.getBitDepth();
		cal = imp.getCalibration().copy();
		
		calibration = cal.pixelWidth;
		voxelDepth = cal.pixelDepth;
		frameRate = cal.fps;
		frames = imp.getNFrames();
		
		cilia = perFrameCilia;
		
		accumulateAveragesFromCilia();
	}
	
	/**	A mean over the values that are numbers: a frame without a value (e.g. the SD of a one-voxel cilium, the bending
	 *	index of a one-point skeleton, a basal-body intensity outside the image) does not empty the time average. */
	private static class FiniteMean {
		double sum = 0.0;
		int n = 0;
		void add(double v){
			if(Double.isFinite(v)){
				sum += v;
				n++;
			}
		}
		double mean(){
			return n > 0 ? sum / n : Double.NaN;
		}
	}
	
	/**
	 * Accumulates and averages the per-frame parameters of the cilium from the already-built
	 * per-frame cilia list, over the frames with a cilium. Shared by both the CellPoint constructor and the
	 * per-frame-Cilium constructor. The skeleton and basal-body values are averaged in computeBBParameters.
	 * 
	 * New in v0.2.2
	 */
	private void accumulateAveragesFromCilia() {
		int counter = 0;
		FiniteMean sdCilium = new FiniteMean(),
				sdC2 = new FiniteMean(),
				sdC3 = new FiniteMean();
		for(int cil = 0; cil < cilia.size(); cil++){
			if(cilia.get(cil).xMax>xMax)	xMax = cilia.get(cil).xMax;
			if(cilia.get(cil).xMin<xMin)	xMin = cilia.get(cil).xMin;
			if(cilia.get(cil).yMax>yMax)	yMax = cilia.get(cil).yMax;
			if(cilia.get(cil).yMin<yMin)	yMin = cilia.get(cil).yMin;
			if(cilia.get(cil).zMax>zMax)	zMax = cilia.get(cil).zMax;
			if(cilia.get(cil).zMin<zMin)	zMin = cilia.get(cil).zMin;

			/*
			 * Skip frames that hold no cilium.
			 *
			 * An object can contain or consist entirely of frames with the basal body only
			 * (linear assignment, classic connection with basal bodies), whose maximumSpan is the sentinel -1.0
			 * and whose volume is 0. Without this guard those sentinels are averaged into the cilium statistics.
			 *
			 * `counter++` sits at the end of the loop, so it is incremented only for frames
			 * that actually have a cilium to make the averages below correct.
			 */
			if(!cilia.get(cil).ciliumAvailable){
				continue;
			}

			surfaceVoxelsAvg += (double) cilia.get(cil).surfaceVoxels;
			voxelsAvg += (double) cilia.get(cil).voxels;
			volumeAvg += cilia.get(cil).volume;
			surfaceAvg += cilia.get(cil).surface;
			sphereRadiusAvg += cilia.get(cil).sphereRadius;
			shapeComplexityAvg += cilia.get(cil).shapeComplexity;
			maximumSpanAvg += cilia.get(cil).maximumSpan;	// Implemented in v0.2.2
			xCAvg += cilia.get(cil).xC;
			yCAvg += cilia.get(cil).yC;
			zCAvg += cilia.get(cil).zC;
			
			colocalizedVolumeC2Avg += cilia.get(cil).colocalizedVolumeC2;
			colocalizedFractionC2Avg += cilia.get(cil).colocalizedFractionC2;
			colocalizedVolumeC3Avg += cilia.get(cil).colocalizedVolumeC3;
			colocalizedFractionC3Avg += cilia.get(cil).colocalizedFractionC3;
			
			colocalizedCompToBGVolumeC2Avg += cilia.get(cil).colocalizedCompToBGVolumeC2;
			colocalizedCompToBGFractionC2Avg += cilia.get(cil).colocalizedCompToBGFractionC2;
			colocalizedCompToBGVolumeC3Avg += cilia.get(cil).colocalizedCompToBGVolumeC3;
			colocalizedCompToBGFractionC3Avg += cilia.get(cil).colocalizedCompToBGFractionC3;
					
			maxCiliumIntensityAvg += cilia.get(cil).maxCiliumIntensity;
			maxTenPercentCiliumIntensityAvg += cilia.get(cil).maxTenPercentCiliumIntensity;
			minCiliumIntensityAvg += cilia.get(cil).minCiliumIntensity;
			averageCiliumIntensityAvg += cilia.get(cil).averageCiliumIntensity;
			sdCilium.add(cilia.get(cil).SDCiliumIntensity);
			
			maxC2IntensityAvg += cilia.get(cil).maxC2Intensity;
			maxTenPercentC2IntensityAvg += cilia.get(cil).maxTenPercentC2Intensity;
			minC2IntensityAvg += cilia.get(cil).minC2Intensity;
			averageC2IntensityAvg += cilia.get(cil).averageC2Intensity;
			sdC2.add(cilia.get(cil).SDC2Intensity);
					
			maxC3IntensityAvg += cilia.get(cil).maxC3Intensity;
			maxTenPercentC3IntensityAvg += cilia.get(cil).maxTenPercentC3Intensity;
			minC3IntensityAvg += cilia.get(cil).minC3Intensity;
			averageC3IntensityAvg += cilia.get(cil).averageC3Intensity;
			sdC3.add(cilia.get(cil).SDC3Intensity);
						
			counter++;
		}	


		/*
		 * Return before dividing, leaving ciliumAvailable false so the row is not written as a cilium.
		 */
		if(counter == 0){
			return;
		}

		ciliumAvailable = true;
		
		surfaceVoxelsAvg /= (double) counter;
		voxelsAvg /= (double) counter;
		volumeAvg /= (double) counter;
		surfaceAvg /= (double) counter;
		sphereRadiusAvg /= (double) counter;
		shapeComplexityAvg /= (double) counter;
		maximumSpanAvg /= (double) counter;	// Implemented in v0.2.2
		xCAvg /= (double) counter;
		yCAvg /= (double) counter;
		zCAvg /= (double) counter;	
		
		colocalizedVolumeC2Avg /= (double) counter;
		colocalizedFractionC2Avg /= (double) counter;
		colocalizedVolumeC3Avg /= (double) counter;
		colocalizedFractionC3Avg /= (double) counter;
		
		colocalizedCompToBGVolumeC2Avg /= (double) counter;
		colocalizedCompToBGFractionC2Avg /= (double) counter;
		colocalizedCompToBGVolumeC3Avg /= (double) counter;
		colocalizedCompToBGFractionC3Avg /= (double) counter;
				
		maxCiliumIntensityAvg /= (double) counter;
		maxTenPercentCiliumIntensityAvg /= (double) counter;
		minCiliumIntensityAvg /= (double) counter;
		averageCiliumIntensityAvg /= (double) counter;
		SDCiliumIntensityAvg = sdCilium.mean();
		
		maxC2IntensityAvg /= (double) counter;
		maxTenPercentC2IntensityAvg /= (double) counter;
		minC2IntensityAvg /= (double) counter;
		averageC2IntensityAvg /= (double) counter;
		SDC2IntensityAvg = sdC2.mean();
				
		maxC3IntensityAvg /= (double) counter;
		maxTenPercentC3IntensityAvg /= (double) counter;
		minC3IntensityAvg /= (double) counter;
		averageC3IntensityAvg /= (double) counter;
		SDC3IntensityAvg = sdC3.mean();
	}

	/**
	 * Create timelapse cilium object based on a single basal body
	 * @param bbOnlyCilium: the basal body cilium object
	 * @param imp: the corresponding image
	 * @param progress: for printing messages
	 */
	public TimelapseCilium(Cilium bbOnlyCilium, ImagePlus imp, 
			ProgressReporter progress){
		
		bitDepth = imp.getBitDepth();
		cal = imp.getCalibration().copy();
		
		calibration = cal.pixelWidth; 
		voxelDepth = cal.pixelDepth;
		frameRate = cal.fps;
		frames = imp.getNFrames();
		{
			cilia = new ArrayList<Cilium>(imp.getNFrames());
			cilia.add(bbOnlyCilium);
			
			if(cilia.get(cilia.size()-1).xMax>xMax)	xMax = cilia.get(cilia.size()-1).xMax;
			if(cilia.get(cilia.size()-1).xMin<xMin)	xMin = cilia.get(cilia.size()-1).xMin;
			
			if(cilia.get(cilia.size()-1).yMax>yMax)	yMax = cilia.get(cilia.size()-1).yMax;
			if(cilia.get(cilia.size()-1).yMin<yMin)	yMin = cilia.get(cilia.size()-1).yMin;
			
			if(cilia.get(cilia.size()-1).zMax>zMax)	zMax = cilia.get(cilia.size()-1).zMax;
			if(cilia.get(cilia.size()-1).zMin<zMin)	zMin = cilia.get(cilia.size()-1).zMin;
		}
		
		sklAvailableInAllFrames = false;
		ciliumAvailable = false;
	}
	
	
	/**
	 * Averages the skeleton and basal-body values over time, each over the frames that hold it: the skeleton
	 * values over the frames with a cilium skeleton (a frame with the basal body only has a one-point skeleton
	 * at the basal body, which is not a cilium: it is skipped), the basal-body values over the frames with a
	 * basal body. Run for every object once its frames are complete.
	 */
	public void computeBBParameters() {
		FiniteMean bending = new FiniteMean(), bbCIntC2 = new FiniteMean(), bbCIntC3 = new FiniteMean(), 
				bbIntR1C2 = new FiniteMean(), bbIntR1C3 = new FiniteMean(), bbIntR2C2 = new FiniteMean(), bbIntR2C3 = new FiniteMean();
		int ciliumAndSkeletonFrameCounter = 0,
			bbFrameCounter = 0, 
			ciliumFrameCounter = 0;
		sklAvailableInAllFrames = true;
		
		foundSklAvg = 0.0;
		branchesAvg = 0.0;
		treeLengthAvg = 0.0;
		largestShortestPathOfLargestAvg = 0.0;
		bendingIndexAvg = 0.0;
		orientationVectorAvg = new double [] {0.0, 0.0, 0.0};
		
		bbXAvg = 0.0;
		bbYAvg = 0.0;
		bbZAvg = 0.0;
		bbCenterIntensityC2Avg = 0.0;
		bbCenterIntensityC3Avg = 0.0;
		bbIntensityRadius1C2Avg = 0.0;
		bbIntensityRadius1C3Avg = 0.0;
		bbIntensityRadius2C2Avg = 0.0;
		bbIntensityRadius2C3Avg = 0.0;
		
		for(int cil = 0; cil < cilia.size(); cil++){
			if(cilia.get(cil).bbAvailable) {
				bbXAvg += cilia.get(cil).bbX;
				bbYAvg += cilia.get(cil).bbY;
				bbZAvg += cilia.get(cil).bbZ;
				bbCIntC2.add(cilia.get(cil).bbCenterIntensityC2);
				bbCIntC3.add(cilia.get(cil).bbCenterIntensityC3);
				bbIntR1C2.add(cilia.get(cil).bbIntensityRadius1C2);
				bbIntR1C3.add(cilia.get(cil).bbIntensityRadius1C3);
				bbIntR2C2.add(cilia.get(cil).bbIntensityRadius2C2);
				bbIntR2C3.add(cilia.get(cil).bbIntensityRadius2C3);
				bbFrameCounter ++;
			}			

			if(cilia.get(cil).ciliumAvailable){
				// every frame of the cilium, also one whose skeleton falls into several trees: the quality parameter
				// found skeletons (average) shows such frames (the other skeleton values come from the frames with
				// skeleton values, below: one tree, or no tree but a basal body)
				foundSklAvg += (double)cilia.get(cil).foundSkl;
				ciliumFrameCounter ++;
				
				if(cilia.get(cil).sklAvailable){
					branchesAvg += (double)cilia.get(cil).branches;
					treeLengthAvg += cilia.get(cil).treeLength;
					largestShortestPathOfLargestAvg += cilia.get(cil).largestShortestPathOfLargest;
					orientationVectorAvg [0] += cilia.get(cil).orientationVector[0];
					orientationVectorAvg [1] += cilia.get(cil).orientationVector[1];
					orientationVectorAvg [2] += cilia.get(cil).orientationVector[2];
					bending.add(cilia.get(cil).bendingIndex);
					ciliumAndSkeletonFrameCounter ++;
				}else{
					sklAvailableInAllFrames = false;
				}
			}
		}	

		if(bbFrameCounter>0) {
			bbXAvg /= (double) bbFrameCounter;
			bbYAvg /= (double) bbFrameCounter;
			bbZAvg /= (double) bbFrameCounter;
			bbCenterIntensityC2Avg = bbCIntC2.mean();
			bbCenterIntensityC3Avg = bbCIntC3.mean();
			bbIntensityRadius1C2Avg = bbIntR1C2.mean();
			bbIntensityRadius1C3Avg = bbIntR1C3.mean();
			bbIntensityRadius2C2Avg = bbIntR2C2.mean();
			bbIntensityRadius2C3Avg = bbIntR2C3.mean();
		}					

		if(ciliumFrameCounter > 0) {
			foundSklAvg /= (double) ciliumFrameCounter;
		}else{
			// basal bodies only: no frame with a cilium
			sklAvailableInAllFrames = false;
		}
		framesWithCilium = ciliumFrameCounter;
		framesWithSkeleton = ciliumAndSkeletonFrameCounter;
		framesWithBB = bbFrameCounter;
		if(ciliumAndSkeletonFrameCounter > 0){
			branchesAvg /= (double) ciliumAndSkeletonFrameCounter;
			treeLengthAvg /= (double) ciliumAndSkeletonFrameCounter;
			largestShortestPathOfLargestAvg /= (double) ciliumAndSkeletonFrameCounter;
			orientationVectorAvg [0] /= (double) ciliumAndSkeletonFrameCounter;
			orientationVectorAvg [1] /= (double) ciliumAndSkeletonFrameCounter;
			orientationVectorAvg [2] /= (double) ciliumAndSkeletonFrameCounter;
			bendingIndexAvg = bending.mean();
		}
		bbAvailable = bbFrameCounter > 0;	// only true with a basal body in at least one frame
	}

	/**
	 * Create cilium image as stack
	 * */
	public ImagePlus getCiliumImp(double intensityThresholds [], int channelC2, int channelC3, ProgressReporter progress){
		int width = xMax - xMin + 1 + 4,
				height = yMax - yMin + 1 + 4,
				slices = zMax - zMin + 1 + 2;
		int xCorr = xMin,
				yCorr = yMin,
				zCorr = zMin;
		
		int nrOfChannels = 4;
		
		ImagePlus imp = IJ.createHyperStack("Cilium", width, height, nrOfChannels, slices, frames, bitDepth);
		imp.setCalibration(cal);
		imp.getCalibration().xOrigin = xCorr-2;
		imp.getCalibration().yOrigin = yCorr-2;
		imp.getCalibration().zOrigin = zCorr-1;
		imp.setDisplayMode(IJ.COMPOSITE);
		
		ImagePlus impTemp;
		int index, indexTemp;
		for(int i = 0; i < cilia.size(); i++){
			impTemp = cilia.get(i).getCiliumImpForTimelapse(intensityThresholds, channelC2, channelC3, 
					xMax, xMin, yMax, yMin, zMax, zMin, progress);
			for(int c = 0; c < imp.getNChannels(); c++){
				for(int z = 0; z < imp.getNSlices(); z++){
					for(int x = 0; x < imp.getWidth(); x++){
						for(int y = 0; y < imp.getHeight(); y++){	
							index = imp.getStackIndex(c+1, z+1, cilia.get(i).t+1)-1;
							indexTemp = impTemp.getStackIndex(c+1, z+1, 1)-1;
							imp.getStack().setVoxel(x, y, index,
									impTemp.getStack().getVoxel(x, y, indexTemp));
						}
					}
				}
			}
			impTemp.changes = false;
			impTemp.close();
		}
		
		imp.setC(1);	
		IJ.run(imp, "Cyan", "");
		tools.autoscaleDisplayRange(imp, 0.99);
				
		imp.setC(2);	
		IJ.run(imp, "Grays", "");
		tools.autoscaleDisplayRange(imp, 0.99);
			
		imp.setC(3);	
		IJ.run(imp, "Green", "");
		tools.autoscaleDisplayRange(imp, 0.99);
	
		imp.setC(4);	
		IJ.run(imp, "Red", "");
		tools.autoscaleDisplayRange(imp, 0.99);		
		
		return imp;
	}
}
