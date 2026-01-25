package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;

/**
 * 核心契约类：连接视觉(A), 逻辑(B), 统计(D) 和 UI(C)
 * 每一帧处理完，都会生成这样一个对象，流转于各个模块之间。
 */
public class GymState {
    // --- 原始数据 (由 Member A 提供) ---
    public Pose rawPose;           // ML Kit 返回的原始骨骼数据

    // --- 分析结果 (由 Member B 提供) ---
    public double currentAngle;    // 当前关注的角度（如：手肘或肩膀角度）
    public boolean isGoodForm;     // 动作是否标准 (决定 UI 画红线还是绿线)
    public String feedback;        // 给用户的实时文字建议

    // --- 统计数据 (由 Member D 提供) ---
    public int repCount;           // 动作总次数
    public String currentPhase;    // 运动阶段 (如 "Downing", "Uping", "Holding")

    public GymState(Pose pose) {
        this.rawPose = pose;
        this.currentAngle = 0;
        this.isGoodForm = true;
        this.feedback = "Ready";
        this.repCount = 0;
        this.currentPhase = "Idle";
    }
}