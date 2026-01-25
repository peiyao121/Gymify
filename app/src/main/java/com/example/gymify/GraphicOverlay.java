package com.example.gymify;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseLandmark;

import java.util.Locale;

/**
 * Graphic layer that renders skeletal landmarks and real-time annotations over the camera preview.
 */
public class GraphicOverlay extends View {
    private Pose currentPose;
    private Paint dotPaint;
    private Paint linePaint;
    private Paint textPaint;
    private Paint labelPaint;
    
    // Default dimensions for coordinate scaling
    private int imageWidth = 480;
    private int imageHeight = 640;

    public GraphicOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        setupPaints();
    }

    /**
     * Initializes paint styles for dots, lines, angles, and labels.
     */
    private void setupPaints() {
        dotPaint = new Paint();
        dotPaint.setColor(Color.CYAN);
        dotPaint.setStrokeWidth(15f);
        dotPaint.setStyle(Paint.Style.FILL);

        linePaint = new Paint();
        linePaint.setColor(Color.GREEN);
        linePaint.setStrokeWidth(10f);
        linePaint.setAntiAlias(true);

        textPaint = new Paint();
        textPaint.setColor(Color.YELLOW);
        textPaint.setTextSize(40f);
        textPaint.setFakeBoldText(true);
        textPaint.setShadowLayer(5f, 0, 0, Color.BLACK);

        labelPaint = new Paint();
        labelPaint.setColor(Color.WHITE);
        labelPaint.setTextSize(30f);
        labelPaint.setAntiAlias(true);
    }

    /**
     * Updates source image dimensions for proper coordinate scaling.
     */
    public void setImageSourceInfo(int width, int height) {
        this.imageWidth = width;
        this.imageHeight = height;
    }

    /**
     * Updates the pose data and triggers a redrawing of the view.
     */
    public void updatePose(Pose pose) {
        this.currentPose = pose;
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (currentPose == null) return;

        // Scaling factors based on camera rotation (width/height usually swapped in streaming)
        float scaleX = (float) getWidth() / imageHeight;
        float scaleY = (float) getHeight() / imageWidth;

        // 1. Draw Core Exercise Lines (Shoulder-Elbow-Wrist)
        drawSkeletalLine(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, scaleX, scaleY);
        drawSkeletalLine(canvas, PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST, scaleX, scaleY);
        drawSkeletalLine(canvas, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, scaleX, scaleY);
        drawSkeletalLine(canvas, PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST, scaleX, scaleY);
        
        // 2. Draw Stability Line (Shoulder to Shoulder)
        drawSkeletalLine(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, scaleX, scaleY);

        // 3. Draw Landmarks with Text Labels
        drawLandmarkWithLabel(canvas, PoseLandmark.LEFT_SHOULDER, "L Shoulder", scaleX, scaleY);
        drawLandmarkWithLabel(canvas, PoseLandmark.RIGHT_SHOULDER, "R Shoulder", scaleX, scaleY);
        drawLandmarkWithLabel(canvas, PoseLandmark.LEFT_ELBOW, "L Elbow", scaleX, scaleY);
        drawLandmarkWithLabel(canvas, PoseLandmark.RIGHT_ELBOW, "R Elbow", scaleX, scaleY);
        drawLandmarkWithLabel(canvas, PoseLandmark.LEFT_WRIST, "L Wrist", scaleX, scaleY);
        drawLandmarkWithLabel(canvas, PoseLandmark.RIGHT_WRIST, "R Wrist", scaleX, scaleY);

        // 4. Draw Real-time Joint Angle Annotations
        annotateAngle(canvas, PoseLandmark.LEFT_SHOULDER, PoseLandmark.LEFT_ELBOW, PoseLandmark.LEFT_WRIST, scaleX, scaleY);
        annotateAngle(canvas, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.RIGHT_ELBOW, PoseLandmark.RIGHT_WRIST, scaleX, scaleY);
    }

    /**
     * Draws a line between two skeletal landmarks.
     */
    private void drawSkeletalLine(Canvas canvas, int startType, int endType, float scaleX, float scaleY) {
        PoseLandmark start = currentPose.getPoseLandmark(startType);
        PoseLandmark end = currentPose.getPoseLandmark(endType);
        if (start != null && end != null) {
            canvas.drawLine(
                start.getPosition().x * scaleX, start.getPosition().y * scaleY,
                end.getPosition().x * scaleX, end.getPosition().y * scaleY, 
                linePaint
            );
        }
    }

    /**
     * Draws a cyan dot and a white label at the landmark position.
     */
    private void drawLandmarkWithLabel(Canvas canvas, int type, String label, float scaleX, float scaleY) {
        PoseLandmark landmark = currentPose.getPoseLandmark(type);
        if (landmark != null) {
            float x = landmark.getPosition().x * scaleX;
            float y = landmark.getPosition().y * scaleY;
            canvas.drawCircle(x, y, 12f, dotPaint);
            canvas.drawText(label, x + 20, y + 40, labelPaint);
        }
    }

    /**
     * Calculates and renders the angle at a specific joint.
     */
    private void annotateAngle(Canvas canvas, int p1Type, int p2Type, int p3Type, float scaleX, float scaleY) {
        PoseLandmark p1 = currentPose.getPoseLandmark(p1Type);
        PoseLandmark p2 = currentPose.getPoseLandmark(p2Type);
        PoseLandmark p3 = currentPose.getPoseLandmark(p3Type);

        if (p1 != null && p2 != null && p3 != null) {
            double angle = calculateAngle(p1, p2, p3);
            float x = p2.getPosition().x * scaleX;
            float y = p2.getPosition().y * scaleY;
            canvas.drawText(String.format(Locale.US, "%.1f°", angle), x + 25, y - 25, textPaint);
        }
    }

    /**
     * Standard geometric angle calculation using atan2.
     */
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
