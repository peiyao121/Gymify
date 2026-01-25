package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;

/**
 * Core contract class: Connects Vision (A), Logic (B), Stats (D), and UI (C).
 * An instance of this class is generated for each processed frame and passed between modules.
 */
public class GymState {
    // --- Raw Data (Provided by Member A) ---
    public Pose rawPose;           // Original skeletal data returned by ML Kit

    // --- Analysis Results (Provided by Member B) ---
    public double currentAngle;    // Current angle of interest (e.g., elbow or shoulder angle)
    public boolean isGoodForm;     // Whether the movement is standard (determines UI line color: green or red)
    public String feedback;        // Real-time text feedback for the user

    // --- Statistical Data (Provided by Member D) ---
    public int repCount;           // Total repetition count
    public String currentPhase;    // Movement phase (e.g., "Downing", "Uping", "Holding")

    public GymState(Pose pose) {
        this.rawPose = pose;
        this.currentAngle = 0;
        this.isGoodForm = true;
        this.feedback = "Ready";
        this.repCount = 0;
        this.currentPhase = "Idle";
    }
}