package com.example.gymify;

import com.google.mlkit.vision.pose.Pose;
import java.util.ArrayList;
import java.util.List;

/**
 * 由 Member A (你) 负责的类
 * 采用 Singleton 模式，确保全局唯一录制流
 */
public class PoseRecorder {
    private static PoseRecorder instance;
    
    // 使用预分配或高效集合，避免高频 GC
    // 在实际生产中，建议使用更高效的结构或固定大小的数组缓存
    private List<Pose> sessionData;

    private PoseRecorder() {
        sessionData = new ArrayList<>(1000); // 预分配空间
    }

    public static synchronized PoseRecorder getInstance() {
        if (instance == null) {
            instance = new PoseRecorder();
        }
        return instance;
    }

    /**
     * 高效录制方法
     * 性能要求：Zero-Allocation 或极低开销
     */
    public void record(Pose pose) {
        if (pose == null) return;
        
        // 核心优化思路：
        // 1. 避免在此时创建任何新对象
        // 2. 仅引用 Pose 对象，不进行深拷贝（除非必要）
        sessionData.add(pose);
        
        // 当达到一定数量时，可以异步写入磁盘
    }

    public void clear() {
        sessionData.clear();
    }
}