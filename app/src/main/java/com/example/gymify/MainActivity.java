package com.example.gymify;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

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
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@ExperimentalGetImage
public class MainActivity extends AppCompatActivity {

    private PreviewView viewFinder;
    private GraphicOverlay graphicOverlay;
    private TextView tvDebug;
    private TextView tvCurrentExercise;
    private TextToSpeech tts;
    
    private ExecutorService cameraExecutor;
    private PoseDetector poseDetector;

    private SimpleRepCounter repCounter;
    private PoseRecorder recorder;
    private boolean isRecording = true;
    private String selectedExerciseName = "未选择动作";

    private int currentImageWidth = 0;
    private int currentImageHeight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 1. 绑定 UI 组件
        viewFinder = findViewById(R.id.viewFinder);
        graphicOverlay = findViewById(R.id.graphicOverlay);
        tvDebug = findViewById(R.id.tvDebug);
        tvCurrentExercise = findViewById(R.id.tvCurrentExercise);
        
        Button btnFinish = findViewById(R.id.btnFinish);
        Button btnSelectExercise = findViewById(R.id.btnSelectExercise);
        Button btnRestart = findViewById(R.id.btnRestart); 

        recorder = PoseRecorder.getInstance();
        repCounter = new SimpleRepCounter();

        initTTS();

        // 2. 选择动作逻辑
        String[] exercises = {"Lat Pulldown (高位下拉)", "Bicep Curls (二头弯举)", "Shoulder Press (推肩)"};
        btnSelectExercise.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("请选择运动动作")
                    .setItems(exercises, (dialog, which) -> {
                        selectedExerciseName = exercises[which];
                        tvCurrentExercise.setText("当前动作: " + selectedExerciseName);
                        isRecording = true;
                    })
                    .show();
        });

        // 3. 重置逻辑 (Restart)
        btnRestart.setOnClickListener(v -> {
            if (tts != null && tts.isSpeaking()) {
                tts.stop();
            }
            repCounter.reset();
            recorder.clear();
            isRecording = true;
            runOnUiThread(() -> {
                tvDebug.setText("数据已重置，请开始运动");
                Toast.makeText(this, "Reset Successful", Toast.LENGTH_SHORT).show();
            });
        });

        // 4. 监听关键帧
        repCounter.setOnKeyFrameListener((peak, peakTime, trough, troughTime, count) -> {
            if (!isRecording) return;
            recorder.record(new FrameData(peakTime, peak, currentImageWidth, currentImageHeight));
            recorder.record(new FrameData(troughTime, trough, currentImageWidth, currentImageHeight));
            runOnUiThread(() -> tvDebug.setText("动作: " + selectedExerciseName + "\n计数: " + count));
        });

        btnFinish.setOnClickListener(v -> finishWorkout());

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

    private void initTTS() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.CHINESE);
            }
        });
    }

    /**
     * 核心：在朗读前清洗 Markdown 标识符
     */
    private String cleanTextForSpeech(String text) {
        if (text == null) return "";
        // 正则表达式：删除所有的星号(*)、井号(#)、下划线(_)、减号(-)开头等
        return text.replaceAll("[\\*#_\\-]", "") 
                   .replaceAll("\\s+", " ") // 合并多余空格
                   .trim();
    }

    private void speak(String text) {
        if (tts != null) {
            String cleanText = cleanTextForSpeech(text);
            tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "GymAI_Feedback");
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
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    currentImageWidth = imageProxy.getWidth();
                    currentImageHeight = imageProxy.getHeight();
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
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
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
                .setMessage("当前动作：" + selectedExerciseName + "\n是否开始分析并朗读反馈？")
                .setPositiveButton("确定", (dialog, which) -> requestAiFeedback(selectedExerciseName))
                .setCancelable(false)
                .show();
    }

    private void requestAiFeedback(String exerciseName) {
        tvDebug.setText("AI 教练正在生成建议并准备朗读...");
        List<String> summary = recorder.getSummaryFeatures();
        String myPrompt = "你是一个专业的健身教练。请根据以下数据给出简短的建议，直接说重点。\n" +
                "动作：" + exerciseName + "\n" +
                "数据：" + summary.toString() + "\n" +
                "请用中文回复，字数控制在50字以内，方便朗读。";

        AIFeedbackService.postPrompt(myPrompt, new AIFeedbackService.FeedbackCallback() {
            @Override
            public void onSuccess(String feedback) {
                runOnUiThread(() -> {
                    tvDebug.setText("AI 建议：\n" + feedback);
                    speak(feedback);
                    recorder.clear();
                });
            }
            @Override
            public void onFailure(String error) {
                runOnUiThread(() -> tvDebug.setText("AI 错误：" + error));
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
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