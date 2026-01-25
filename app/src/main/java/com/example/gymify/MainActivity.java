package com.example.gymify;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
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
import com.google.mlkit.vision.pose.PoseLandmark;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private PreviewView viewFinder;
    private TextView tvDebug;
    private ExecutorService cameraExecutor;
    private PoseDetector poseDetector;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        viewFinder = findViewById(R.id.viewFinder);
        tvDebug = findViewById(R.id.tvDebug);

        // 1. 初始化 AI 检测器 (Stream Mode 速度最快)
        PoseDetectorOptions options = new PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build();
        poseDetector = PoseDetection.getClient(options);

        // 2. 开启后台线程处理相机数据，防止卡UI
        cameraExecutor = Executors.newSingleThreadExecutor();

        // 3. 检查权限
        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, 10);
        }
    }

    @androidx.camera.core.ExperimentalGetImage
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                // 预览 UseCase
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

                // AI 分析 UseCase
                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    // 获取相机这一帧画面
                    android.media.Image mediaImage = imageProxy.getImage();

                    if (mediaImage != null) {
                        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());

                        // 发送给 ML Kit 识别
                        poseDetector.process(image)
                                .addOnSuccessListener(this::processPose) // 识别成功，跳转到 processPose 方法
                                .addOnFailureListener(e -> Log.e("GymAI", "AI Error", e))
                                .addOnCompleteListener(task -> imageProxy.close()); // 必须关闭！
                    } else {
                        imageProxy.close();
                    }
                });

                // 选择后置摄像头
                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

                try {
                    cameraProvider.unbindAll();
                    cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
                } catch (Exception exc) {
                    Log.e("GymAI", "Use case binding failed", exc);
                }

            } catch (ExecutionException | InterruptedException e) {
                Log.e("GymAI", "Camera start failed", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    // --- 这里是 Vibe Coding 的核心区域：数据处理 ---
    private void processPose(Pose pose) {
        // 获取左边的三个关键点
        PoseLandmark shoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER);
        PoseLandmark elbow = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW);
        PoseLandmark wrist = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST);

        // 只有当三个点都识别到了，才计算
        if (shoulder != null && elbow != null && wrist != null) {

            // 简单的几何计算
            double angle = calculateAngle(shoulder, elbow, wrist);

            // 回到 UI 线程更新文字
            runOnUiThread(() -> {
                String status = "Move your arm!";
                if (angle > 160) status = "Arm Straight (伸直)";
                else if (angle < 90) status = "Arm Bent (弯曲)";

                tvDebug.setText("Left Arm Angle: " + (int)angle + "°\nStatus: " + status);
            });
        }
    }

    // 数学老师教的 atan2 计算法
    private double calculateAngle(PoseLandmark first, PoseLandmark mid, PoseLandmark last) {
        double result = Math.toDegrees(
                Math.atan2(last.getPosition().y - mid.getPosition().y, last.getPosition().x - mid.getPosition().x) -
                        Math.atan2(first.getPosition().y - mid.getPosition().y, first.getPosition().x - mid.getPosition().x)
        );
        result = Math.abs(result);
        if (result > 180) result = 360.0 - result;
        return result;
    }

    private boolean allPermissionsGranted() {
        return ContextCompat.checkSelfPermission(getBaseContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 10) {
            if (allPermissionsGranted()) {
                startCamera();
            } else {
                Toast.makeText(this, "Permissions not granted by the user.", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }
}