package com.example.gymify;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;

import java.util.List;

public class GraphicOverlay extends View {
    private Pose currentPose;
    private Paint dotPaint;
    private Paint linePaint;
    private Paint textPaint;
    
    // 用于坐标缩放
    private int imageWidth = 480;
    private int imageHeight = 640;

    public GraphicOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        setupPaints();
    }

    private void setupPaints() {
        dotPaint = new Paint();
        dotPaint.setColor(Color.CYAN);
        dotPaint.setStrokeWidth(12f);
        dotPaint.setStyle(Paint.Style.FILL);

        linePaint = new Paint();
        linePaint.setColor(Color.GREEN);
        linePaint.setStrokeWidth(8f);

        textPaint = new Paint();
        textPaint.setColor(Color.YELLOW);
        textPaint.setTextSize(45f);
        textPaint.setFakeBoldText(true);
    }

    public void setImageSourceInfo(int width, int height) {
        this.imageWidth = width;
        this.imageHeight = height;
    }

    public void updatePose(Pose pose) {
        this.currentPose = pose;
        postInvalidate(); // 刷新界面
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (currentPose == null) return;

        // 计算缩放比例 (假设全屏预览)
        float scaleX = (float) getWidth() / imageHeight; // 注意：由于相机旋转，宽高通常是颠倒的
        float scaleY = (float) getHeight() / imageWidth;

        // 1. 绘制线条 (高位下拉核心：肩-肘-腕)
        drawEdge(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, scaleX, scaleY);
        drawEdge(canvas, PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST, scaleX, scaleY);
        drawEdge(canvas, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, scaleX, scaleY);
        drawEdge(canvas, PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST, scaleX, scaleY);
        drawEdge(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, scaleX, scaleY); // 两肩连线，观察是否耸肩

        // 2. 绘制关键点并计算角度
        drawAngle(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST, scaleX, scaleY);
        drawAngle(canvas, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST, scaleX, scaleY);
    }

    private void drawEdge(Canvas canvas, int startType, int endType, float scaleX, float scaleY) {
        PoseLandmark start = currentPose.getPoseLandmark(startType);
        PoseLandmark end = currentPose.getPoseLandmark(endType);
        if (start != null && end != null) {
            canvas.drawLine(start.getPosition().x * scaleX, start.getPosition().y * scaleY,
                    end.getPosition().x * scaleX, end.getPosition().y * scaleY, linePaint);
        }
    }

    private void drawAngle(Canvas canvas, int first, int mid, int last, float scaleX, float scaleY) {
        PoseLandmark p1 = currentPose.getPoseLandmark(first);
        PoseLandmark p2 = currentPose.getPoseLandmark(mid);
        PoseLandmark p3 = currentPose.getPoseLandmark(last);

        if (p1 != null && p2 != null && p3 != null) {
            double angle = calculateAngle(p1, p2, p3);
            float x = p2.getPosition().x * scaleX;
            float y = p2.getPosition().y * scaleY;
            canvas.drawCircle(x, y, 15f, dotPaint);
            canvas.drawText((int)angle + "°", x + 20, y - 20, textPaint);
        }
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