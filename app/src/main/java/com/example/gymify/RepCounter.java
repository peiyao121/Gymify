package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;

/**
 * 由 Member D 开发，Member A 调用接口
 */
public class RepCounter {
    private int count = 0;

    /**
     * 每一帧的处理接口
     * @param pose 当前帧的姿态
     * @param exerciseType 练习类型 (如 "LAT_PULLDOWN")
     * @return 当前累计的次数
     */
    public int processFrame(Pose pose, String exerciseType) {
        // 这里由队友实现具体的计数逻辑 (如状态机)
        // 暂时简单返回模拟数据
        return count;
    }
}