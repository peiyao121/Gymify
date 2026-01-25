package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;

public class SimpleRepCounter {

    // Output result
    private int repCount = 0;

    // State Flag: Did the user reach the bottom position?
    // This acts as the memory of the "False" (Flexed) state
    private boolean hasReachedBottom = false;

    // Thresholds (Degrees)
    // Extended (Straight) -> True state
    private static final double EXTENDED_THRESHOLD = 150.0;
    // Flexed (Bent) -> False state
    private static final double FLEXED_THRESHOLD = 80.0;

    /**
     * Main Logic
     * Call this method every frame.
     */
    public int processPose(Pose pose) {
        if (pose == null) return repCount;

        // 1. Get Landmarks (Left Elbow Angle for Lat Pulldown)
        PoseLandmark shoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER);
        PoseLandmark elbow = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW);
        PoseLandmark wrist = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST);

        // Safety check: ensure points exist
        if (shoulder == null || elbow == null || wrist == null) {
            return repCount;
        }

        // 2. Calculate Angle
        double angle = calculateAngle(shoulder, elbow, wrist);

        // 3. State Machine Logic (True -> False -> True)

        // Phase: Going Down (Flexing)
        // Logic: When angle < 80, we are in "False/Bent" state
        if (angle < FLEXED_THRESHOLD) {
            hasReachedBottom = true;
        }

        // Phase: Going Up (Extending)
        // Logic: When angle > 150, we are in "True/Straight" state
        else if (angle > EXTENDED_THRESHOLD) {
            // Check if we came from the "False" state
            if (hasReachedBottom) {
                repCount++;         // Count + 1
                hasReachedBottom = false; // Reset flag for next rep
            }
        }

        return repCount;
    }

    // Helper: Reset counter
    public void reset() {
        repCount = 0;
        hasReachedBottom = false;
    }

    // Helper: Angle Math
    private double calculateAngle(PoseLandmark first, PoseLandmark mid, PoseLandmark last) {
        double result = Math.toDegrees(
                Math.atan2(last.getPosition().y - mid.getPosition().y, last.getPosition().x - mid.getPosition().x) -
                        Math.atan2(first.getPosition().y - mid.getPosition().y, first.getPosition().x - mid.getPosition().x)
        );
        result = Math.abs(result);
        if (result > 180) {
            result = 360.0 - result;
        }
        return result;
    }
}