package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;
import java.util.Locale;

/**
 * Data class for recording movement features of a single frame.
 * Optimized to use shoulder midpoint (CX) for stability analysis, supporting back-view filming.
 */
public class FrameData {
    public long timestamp;
    public double leftElbowAngle;
    public double rightElbowAngle;
    public float leftWristY;
    public float rightWristY;
    public float leftShoulderY;
    public float rightShoulderY;
    
    // Core stability feature: X-coordinate of the body centerline (midpoint between shoulders)
    public float centerX; 

    public FrameData(long timestamp, Pose pose, int width, int height) {
        this.timestamp = timestamp;
        
        if (pose != null && !pose.getAllPoseLandmarks().isEmpty()) {
            PoseLandmark lShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER);
            PoseLandmark lElbow = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW);
            PoseLandmark lWrist = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST);
            
            PoseLandmark rShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER);
            PoseLandmark rElbow = pose.getPoseLandmark(PoseLandmark.RIGHT_ELBOW);
            PoseLandmark rWrist = pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST);

            // 1. Calculate angles
            this.leftElbowAngle = calculateAngle(lShoulder, lElbow, lWrist);
            this.rightElbowAngle = calculateAngle(rShoulder, rElbow, rWrist);

            // 2. Extract normalized coordinates
            this.leftWristY = normalize(lWrist, height, false);
            this.rightWristY = normalize(rWrist, height, false);
            this.leftShoulderY = normalize(lShoulder, height, false);
            this.rightShoulderY = normalize(rShoulder, height, false);

            // 3. Body stability: use shoulder midpoint as the body center (CX)
            if (lShoulder != null && rShoulder != null) {
                float midX = (lShoulder.getPosition().x + rShoulder.getPosition().x) / 2.0f;
                this.centerX = midX / width;
            } else {
                this.centerX = 0.5f; // Default center
            }
        }
    }

    private double calculateAngle(PoseLandmark first, PoseLandmark mid, PoseLandmark last) {
        if (first == null || mid == null || last == null) return 0;
        double result = Math.toDegrees(
                Math.atan2(last.getPosition().y - mid.getPosition().y, last.getPosition().x - mid.getPosition().x) -
                        Math.atan2(first.getPosition().y - mid.getPosition().y, first.getPosition().x - mid.getPosition().x)
        );
        result = Math.abs(result);
        if (result > 180) result = 360.0 - result;
        return result;
    }

    private float normalize(PoseLandmark landmark, int dimension, boolean isX) {
        if (landmark == null || dimension <= 0) return 0;
        float pos = isX ? landmark.getPosition().x : landmark.getPosition().y;
        return pos / dimension;
    }

    @Override
    public String toString() {
        return String.format(Locale.US,
            "{\"t\":%d,\"la\":%.1f,\"ra\":%.1f,\"lwy\":%.3f,\"rwy\":%.3f,\"lsy\":%.3f,\"rsy\":%.3f,\"cx\":%.3f}",
            timestamp, leftElbowAngle, rightElbowAngle, leftWristY, rightWristY, leftShoulderY, rightShoulderY, centerX);
    }
}