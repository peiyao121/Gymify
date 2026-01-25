package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;
import java.util.Locale;

/**
 * 每一帧的特征数据记录类
 * 优化：使用双肩中点替代鼻子，以支持背面拍摄
 */
public class FrameData {
    public long timestamp;
    public double leftElbowAngle;
    public double rightElbowAngle;
    public float leftWristY;
    public float rightWristY;
    public float leftShoulderY;
    public float rightShoulderY;
    
    // 核心稳定性特征：记录身体中心线（双肩中点）的 X 轴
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

            // 1. 计算角度
            this.leftElbowAngle = calculateAngle(lShoulder, lElbow, lWrist);
            this.rightElbowAngle = calculateAngle(rShoulder, rElbow, rWrist);

            // 2. 提取归一化坐标
            this.leftWristY = normalize(lWrist, height, false);
            this.rightWristY = normalize(rWrist, height, false);
            this.leftShoulderY = normalize(lShoulder, height, false);
            this.rightShoulderY = normalize(rShoulder, height, false);

            // 3. 关键改进：使用双肩中点作为身体中心 (Center X)
            // 无论正拍还是背拍，肩膀中点都是判断身体是否歪斜的最佳参考
            if (lShoulder != null && rShoulder != null) {
                float midX = (lShoulder.getPosition().x + rShoulder.getPosition().x) / 2.0f;
                this.centerX = midX / width;
            } else {
                this.centerX = 0.5f; // 默认居中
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
        // 保持 JSON Key 为 "nx" (或者改为 "cx")，为了不破坏 AI 接口，我们可以暂存为 "cx" 并备注
        return String.format(Locale.US,
            "{\"t\":%d,\"la\":%.1f,\"ra\":%.1f,\"lwy\":%.3f,\"rwy\":%.3f,\"lsy\":%.3f,\"rsy\":%.3f,\"cx\":%.3f}",
            timestamp, leftElbowAngle, rightElbowAngle, leftWristY, rightWristY, leftShoulderY, rightShoulderY, centerX);
    }
}