package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;

public class SimpleRepCounter {
    private int repCount = 0;
    private boolean isDown = false;

    // 140/100 阈值
    private static final double EXTENDED_THRESHOLD = 140.0; 
    private static final double FLEXED_THRESHOLD = 100.0;   

    private Pose bestPeakPose;   
    private Pose bestTroughPose; 
    private long peakTimestamp;
    private long troughTimestamp;
    
    private double minAvgAngleObserved = 360.0;
    private double maxAvgAngleObserved = 0.0;

    public interface OnKeyFrameListener {
        void onRepDataCaptured(Pose peak, long peakTime, Pose trough, long troughTime, int count);
    }

    private OnKeyFrameListener listener;
    public void setOnKeyFrameListener(OnKeyFrameListener listener) { this.listener = listener; }

    /**
     * 重置计数器状态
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

    public int processPose(Pose pose, long timestamp) {
        if (pose == null) return repCount;

        // 获取左右两侧关键点
        PoseLandmark ls = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER);
        PoseLandmark le = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW);
        PoseLandmark lw = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST);
        
        PoseLandmark rs = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER);
        PoseLandmark re = pose.getPoseLandmark(PoseLandmark.RIGHT_ELBOW);
        PoseLandmark rw = pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST);

        // 如果有一侧完全丢失，跳过此帧 (保证数据完整性)
        if (ls == null || le == null || lw == null || rs == null || re == null || rw == null) {
            return repCount;
        }

        double leftAngle = calculateAngle(ls, le, lw);
        double rightAngle = calculateAngle(rs, re, rw);
        
        // 使用双臂平均角度作为核心判断依据
        double avgAngle = (leftAngle + rightAngle) / 2.0;

        // 持续追踪本个 Rep 中的极值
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

        // --- 核心逻辑改进：双臂均需满足基本条件 ---
        // 1. 进入下拉状态：平均角度小于阈值
        if (avgAngle < FLEXED_THRESHOLD && !isDown) {
            isDown = true;
        } 
        // 2. 回到起始状态：平均角度大于阈值，且必须处于 isDown 状态
        else if (avgAngle > EXTENDED_THRESHOLD && isDown) {
            repCount++;
            isDown = false;
            
            if (listener != null && bestPeakPose != null && bestTroughPose != null) {
                listener.onRepDataCaptured(bestPeakPose, peakTimestamp, bestTroughPose, troughTimestamp, repCount);
            }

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