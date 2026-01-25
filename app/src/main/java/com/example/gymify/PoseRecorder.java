package com.example.gymify;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 核心数据存储器：负责收集每一帧的特征数据并进行统计分析
 */
public class PoseRecorder {
    private static PoseRecorder instance;
    private final List<FrameData> frameList;

    private PoseRecorder() {
        frameList = new ArrayList<>(1000);
    }

    public static synchronized PoseRecorder getInstance() {
        if (instance == null) {
            instance = new PoseRecorder();
        }
        return instance;
    }

    public void record(FrameData data) {
        if (data != null) {
            frameList.add(data);
        }
    }

    /**
     * 获取汇总特征值，供 AI 分析使用
     */
    public List<String> getSummaryFeatures() {
        List<String> summary = new ArrayList<>();
        if (frameList.isEmpty()) return summary;

        double sumTroughAngle = 0;
        int troughCount = 0;
        double sumPeakAngle = 0;
        int peakCount = 0;
        float shoulderYSum = 0;
        
        for (FrameData frame : frameList) {
            if (frame.leftElbowAngle < 100) { 
                sumTroughAngle += (frame.leftElbowAngle + frame.rightElbowAngle) / 2.0;
                troughCount++;
            } else if (frame.leftElbowAngle > 130) {
                sumPeakAngle += (frame.leftElbowAngle + frame.rightElbowAngle) / 2.0;
                peakCount++;
            }
            shoulderYSum += (frame.leftShoulderY + frame.rightShoulderY) / 2.0f;
        }

        if (troughCount > 0) summary.add(String.format(Locale.US, "AvgTroughAngle:%.1f", sumTroughAngle / troughCount));
        if (peakCount > 0) summary.add(String.format(Locale.US, "AvgPeakAngle:%.1f", sumPeakAngle / peakCount));
        summary.add(String.format(Locale.US, "AvgShoulderY:%.3f", shoulderYSum / (frameList.isEmpty() ? 1 : frameList.size())));

        return summary;
    }

    /**
     * 获取所有帧的 JSON 格式数据列表
     */
    public List<String> getAllFramesAsJsonList() {
        List<String> jsonList = new ArrayList<>();
        for (FrameData frame : frameList) {
            jsonList.add(frame.toString());
        }
        return jsonList;
    }

    public void clear() {
        frameList.clear();
    }
}