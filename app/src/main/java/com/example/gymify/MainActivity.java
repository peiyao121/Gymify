package com.example.gymify;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseDetection;
import com.google.mlkit.vision.pose.PoseDetector;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@ExperimentalGetImage
public class MainActivity extends AppCompatActivity {

    private PreviewView viewFinder;
    private GraphicOverlay graphicOverlay;
    private TextView tvDebug;
    private TextView tvCurrentExercise;
    
    private ExecutorService cameraExecutor;
    private PoseDetector poseDetector;

    private SimpleRepCounter repCounter;
    private PoseRecorder recorder;
    private boolean isRecording = true;
    private String selectedExerciseName = "点击下方按钮选择动作";

    private int currentImageWidth = 0;
    private int currentImageHeight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 绑定 UI 组件
        viewFinder = findViewById(R.id.viewFinder);
        graphicOverlay = findViewById(R.id.graphicOverlay);
        tvDebug = findViewById(R.id.tvDebug);
        tvCurrentExercise = findViewById(R.id.tvCurrentExercise);
        Button btnFinish = findViewById(R.id.btnFinish);
        Button btnSelectExercise = findViewById(R.id.btnSelectExercise);

        // 初始化各个模块
        recorder = PoseRecorder.getInstance();
        repCounter = new SimpleRepCounter();

        // 1. 设置动作选择按钮逻辑
        String[] exercises = {"Lat Pulldown (高位下拉)", "Bicep Curls (二头弯举)", "Shoulder Press (推肩)"};
        btnSelectExercise.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("请选择运动动作")
                    .setItems(exercises, (dialog, which) -> {
                        selectedExerciseName = exercises[which];
                        tvCurrentExercise.setText("当前动作: " + selectedExerciseName);
                        isRecording = true; // 选择后开始录制
                    })
                    .show();
        });

        // 2. 监听关键帧捕获
        repCounter.setOnKeyFrameListener((peak, peakTime, trough, troughTime, count) -> {
            if (!isRecording) return;
            recorder.record(new FrameData(peakTime, peak, currentImageWidth, currentImageHeight));
            recorder.record(new FrameData(troughTime, trough, currentImageWidth, currentImageHeight));
            
            runOnUiThread(() -> tvDebug.setText("动作: " + selectedExerciseName + "\n完成次数: " + count));
        });

        // 3. 结束按钮
        btnFinish.setOnClickListener(v -> finishWorkout());

        // 4. 初始化相机与 AI
        PoseDetectorOptions options = new PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build();
        poseDetector = PoseDetection.getClient(options);
        cameraExecutor = Executors.newSingleThreadExecutor();

        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, 10);
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetRotation(getWindowManager().getDefaultDisplay().getRotation())
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    currentImageWidth = imageProxy.getWidth();
                    currentImageHeight = imageProxy.getHeight();
                    
                    // 修正：参数顺序应为 (width, height)
                    if (graphicOverlay != null) {
                        graphicOverlay.setImageSourceInfo(currentImageWidth, currentImageHeight);
                    }
                    
                    android.media.Image mediaImage = imageProxy.getImage();
                    if (mediaImage != null) {
                        long frameTimestamp = System.currentTimeMillis();
                        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
                        poseDetector.process(image)
                                .addOnSuccessListener(pose -> processPose(pose, frameTimestamp))
                                .addOnFailureListener(e -> Log.e("GymAI", "AI Error", e))
                                .addOnCompleteListener(task -> imageProxy.close());
                    } else {
                        imageProxy.close();
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
                if (cameraProvider != null) {
                    cameraProvider.unbindAll();
                    cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
                }
            } catch (ExecutionException | InterruptedException e) {
                Log.e("GymAI", "Camera start failed", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void processPose(Pose pose, long timestamp) {
        if (pose == null || pose.getAllPoseLandmarks().isEmpty()) return;
        runOnUiThread(() -> { if (graphicOverlay != null) graphicOverlay.updatePose(pose); });
        repCounter.processPose(pose, timestamp);
    }

    private void finishWorkout() {
        isRecording = false;
        new AlertDialog.Builder(this)
                .setTitle("锻炼结束")
                .setMessage("当前动作：" + selectedExerciseName + "\n数据采集完毕，是否开始分析？")
                .setPositiveButton("确定", (dialog, which) -> requestAiFeedback(selectedExerciseName))
                .setCancelable(false)
                .show();
    }

    private void requestAiFeedback(String exerciseName) {
        tvDebug.setText("AI 教练正在深入分析 " + exerciseName + "...");
        
        List<String> summary = recorder.getSummaryFeatures();
        List<String> frames = recorder.getAllFramesAsJsonList();

        String myPrompt = "你是一个专业的健身教练\n" +
                "用户刚才进行的动作是：" + exerciseName + "\n\n" +
                "【数据定义说明】\n" +
                "- AvgTroughAngle: 最低点(动作顶点)平均手肘角度 (数值越小代表下拉越深)\n" +
                "- AvgPeakAngle: 最高点(动作起始)平均手肘角度 (接近180度代表手臂完全伸直)\n" +
                "- AvgShoulderY: 肩膀在整组动作中的平均垂直位置 (归一化0-1，0顶1底)\n" +
                "- t: 每一帧发生的精确时间戳 (毫秒)，用于分析节奏 Tempo\n" +
                "- la/ra: 左/右手肘实时夹角 (Angle)\n" +
                "- lwy/rwy: 左/右手腕垂直位置 (Wrist Y)\n" +
                "- lsy/rsy: 左/右肩膀垂直位置 (Shoulder Y)\n" +
                "- cx: 身体中心线 X 轴位置 (Center X，基于双肩中点)\n\n" +
                "=== 统计汇总数据 ===\n" +
                summary.toString() + "\n\n" +
                "=== 关键帧细节数据 ===\n" +
                frames.toString() + "\n\n" +
                "请根据以上数据，给出一份简短且专业的反馈。重点关注动作幅度、耸肩情况和动作节奏。";

        AIFeedbackService.postPrompt(myPrompt, new AIFeedbackService.FeedbackCallback() {
            @Override
            public void onSuccess(String feedback) {
                runOnUiThread(() -> {
                    tvDebug.setText("AI 教练建议：\n" + feedback);
                    recorder.clear();
                });
            }

            @Override
            public void onFailure(String error) {
                runOnUiThread(() -> tvDebug.setText("AI 错误：" + error));
            }
        });
    }

    private boolean allPermissionsGranted() {
        return ContextCompat.checkSelfPermission(getBaseContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 10 && allPermissionsGranted()) startCamera();
    }
}