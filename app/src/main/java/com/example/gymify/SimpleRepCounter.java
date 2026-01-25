package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;

public class SimpleRepCounter {
    private int repCount = 0;
    private boolean isDown = false;

    // Thresholds: 140/100 degrees
    private static final double EXTENDED_THRESHOLD = 140.0; 
    private static final double FLEXED_THRESHOLD = 100.0;   

    private Pose bestPeakPose;   
    private Pose bestTroughPose; 
    private long peakTimestamp;
    private long troughTimestamp;
    
    private double minAvgAngleObserved = 360.0;
    private double maxAvgAngleObserved = 0.0;

    public interface OnKeyFrameListener {
        /**
         * Triggered when a complete rep is finished, returning the best peak and trough poses.
         */
        void onRepDataCaptured(Pose peak, long peakTime, Pose trough, long troughTime, int count);
    }

    private OnKeyFrameListener listener;
    public void setOnKeyFrameListener(OnKeyFrameListener listener) { this.listener = listener; }

    /**
     * Resets the counter state.
     */
    public void reset() {
        repCount = 0;
        isDown = false;
        bestPeakPose = null;
        bestTroughPose = null;
        peakTimestamp = 0;
        troughTimestamp = 0;
        minAvgAngleObserved = 360.0;
        maxAvgAngleObserved = 0.0;
    }

    public int getRepCount() {
        return repCount;
    }

    /**
     * Processes each pose frame to detect reps and capture keyframes.
     */
    public int processPose(Pose pose, long timestamp) {
        if (pose == null) return repCount;

        // Get keypoints for both sides
        PoseLandmark ls = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER);
        PoseLandmark le = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW);
        PoseLandmark lw = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST);
        
        PoseLandmark rs = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER);
        PoseLandmark re = pose.getPoseLandmark(PoseLandmark.RIGHT_ELBOW);
        PoseLandmark rw = pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST);

        // Skip frame if data is missing to avoid incorrect calculations
        if (ls == null || le == null || lw == null || rs == null || re == null || rw == null) {
            return repCount;
        }

        double leftAngle = calculateAngle(ls, le, lw);
        double rightAngle = calculateAngle(rs, re, rw);
        
        // Use average angle of both arms as the primary signal
        double avgAngle = (leftAngle + rightAngle) / 2.0;

        // Track extreme points within the current rep
        if (avgAngle < minAvgAngleObserved) {
            minAvgAngleObserved = avgAngle;
            bestTroughPose = pose; 
            troughTimestamp = timestamp;
        }
        if (avgAngle > maxAvgAngleObserved) {
            maxAvgAngleObserved = avgAngle;
            bestPeakPose = pose;   
            peakTimestamp = timestamp;
        }

        // State machine logic
        // 1. Enter flexed (down) state: avg angle below flexed threshold
        if (avgAngle < FLEXED_THRESHOLD && !isDown) {
            isDown = true;
        } 
        // 2. Return to extended (start) state: avg angle above extended threshold while previously flexed
        else if (avgAngle > EXTENDED_THRESHOLD && isDown) {
            repCount++;
            isDown = false;
            
            if (listener != null && bestPeakPose != null && bestTroughPose != null) {
                // Callback with peak and trough frames including original timestamps
                listener.onRepDataCaptured(bestPeakPose, peakTimestamp, bestTroughPose, troughTimestamp, repCount);
            }

            // Reset extreme tracking for the next rep
            minAvgAngleObserved = 360.0;
            maxAvgAngleObserved = 0.0;
        }

        return repCount;
    }

    private double calculateAngle(PoseLandmark first, PoseLandmark mid, PoseLandmark last) {
        double result = Math.toDegrees(
                Math.atan2(last.getPosition().y - mid.getPosition().y, last.getPosition().x - mid.getPosition().x) -
                        Math.atan2(first.getPosition().y - mid.getPosition().y, first.getPosition().x - mid.getPosition().x)
        );
        result = Math.abs(result);
        if (result > 180) result = 360.0 - result;
        return result;
    }
}