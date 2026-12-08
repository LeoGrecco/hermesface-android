package com.hermesface.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.LinearInterpolator;

public class FaceView extends View {

    public enum State { NEUTRAL, LISTENING, THINKING, SPEAKING, ERROR }

    private static final int CYAN = Color.rgb(142, 209, 252);

    private State state = State.NEUTRAL;
    private float speaking = 0f;
    private float blink = 0f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ValueAnimator mouthAnim;
    private ValueAnimator blinkAnim;

    public FaceView(Context context) {
        super(context);
        setBackgroundColor(Color.BLACK);
        paint.setColor(CYAN);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        startBlinkLoop();
    }

    public void setState(State newState) {
        if (newState == state) {
            invalidate();
            return;
        }
        state = newState;
        if (newState == State.SPEAKING) {
            startMouth();
        } else {
            stopMouth();
        }
        invalidate();
    }

    private void startMouth() {
        stopMouth();
        mouthAnim = ValueAnimator.ofFloat(0f, 1f);
        mouthAnim.setDuration(220);
        mouthAnim.setRepeatCount(ValueAnimator.INFINITE);
        mouthAnim.setInterpolator(new LinearInterpolator());
        mouthAnim.addUpdateListener(a -> {
            speaking = (float) a.getAnimatedValue();
            invalidate();
        });
        mouthAnim.start();
    }

    private void stopMouth() {
        if (mouthAnim != null) {
            mouthAnim.cancel();
            mouthAnim = null;
        }
        speaking = 0f;
    }

    private void startBlinkLoop() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (state == State.NEUTRAL) {
                    blinkAnim = ValueAnimator.ofFloat(0f, 1f, 0f);
                    blinkAnim.setDuration(180);
                    blinkAnim.addUpdateListener(a -> {
                        blink = (float) a.getAnimatedValue();
                        invalidate();
                    });
                    blinkAnim.start();
                    handler.postDelayed(this, 4200);
                } else {
                    handler.postDelayed(this, 1800);
                }
            }
        });
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        float s = Math.min(w, h) * 0.82f;
        float cx = w / 2f;
        float eyeY = h * 0.385f;
        float mouthY = h * 0.645f;
        float eyeDX = s * 0.185f;
        float eyeR = s * 0.070f;
        float eyeH = s * 0.185f;
        float mouthW = s * 0.235f;

        float ry = eyeH / 2f;
        if (state == State.NEUTRAL) {
            ry *= 1f - 0.92f * blink;
        }

        switch (state) {
            case NEUTRAL: {
                paint.setStyle(Paint.Style.FILL);
                drawEyeOval(canvas, cx - eyeDX, eyeY - ry, eyeR, ry);
                drawEyeOval(canvas, cx + eyeDX, eyeY - ry, eyeR, ry);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.045f);
                Path smile = new Path();
                smile.moveTo(cx - mouthW, mouthY + s * 0.015f);
                smile.quadTo(cx, mouthY + s * 0.115f, cx + mouthW, mouthY + s * 0.015f);
                canvas.drawPath(smile, paint);
                break;
            }
            case LISTENING: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.050f);
                drawUpArc(canvas, cx - eyeDX, eyeY, eyeR, s * 0.135f);
                drawUpArc(canvas, cx + eyeDX, eyeY, eyeR, s * 0.135f);
                Path smile = new Path();
                smile.moveTo(cx - mouthW, mouthY - s * 0.015f);
                smile.quadTo(cx, mouthY + s * 0.205f, cx + mouthW, mouthY - s * 0.015f);
                canvas.drawPath(smile, paint);
                break;
            }
            case THINKING: {
                paint.setStyle(Paint.Style.FILL);
                drawAngryEye(canvas, cx - eyeDX, eyeY, eyeR, eyeH);
                drawAngryEye(canvas, cx + eyeDX, eyeY, eyeR, eyeH);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.045f);
                canvas.drawLine(cx - s * 0.115f, mouthY + s * 0.02f,
                        cx + s * 0.115f, mouthY - s * 0.02f, paint);
                break;
            }
            case SPEAKING: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.050f);
                drawUpArc(canvas, cx - eyeDX, eyeY, eyeR, s * 0.135f);
                drawUpArc(canvas, cx + eyeDX, eyeY, eyeR, s * 0.135f);
                float mouthH = s * (0.020f + 0.190f * speaking);
                float left = cx - s * 0.185f;
                float top = mouthY - mouthH / 2f;
                paint.setStyle(Paint.Style.FILL);
                canvas.drawOval(left, top, left + s * 0.37f, top + mouthH, paint);
                break;
            }
            case ERROR: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.045f);
                canvas.drawLine(cx - eyeDX - eyeR, eyeY, cx - eyeDX + eyeR, eyeY, paint);
                canvas.drawLine(cx + eyeDX - eyeR, eyeY, cx + eyeDX + eyeR, eyeY, paint);
                Path frown = new Path();
                frown.moveTo(cx - mouthW, mouthY + s * 0.085f);
                frown.quadTo(cx, mouthY - s * 0.105f, cx + mouthW, mouthY + s * 0.085f);
                canvas.drawPath(frown, paint);
                break;
            }
        }
    }

    private void drawEyeOval(Canvas canvas, float cx, float top, float rx, float ry) {
        canvas.drawOval(cx - rx, top, cx + rx, top + ry * 2f, paint);
    }

    private void drawUpArc(Canvas canvas, float cx, float cy, float rx, float ry) {
        Path p = new Path();
        p.moveTo(cx - rx, cy);
        p.quadTo(cx, cy - ry * 2f, cx + rx, cy);
        canvas.drawPath(p, paint);
    }

    private void drawAngryEye(Canvas canvas, float cx, float cy, float rx, float ry) {
        Path p = new Path();
        p.moveTo(cx - rx, cy - ry * 0.55f);
        p.lineTo(cx + rx, cy + ry * 0.25f);
        p.lineTo(cx - rx * 0.15f, cy + ry * 0.55f);
        p.close();
        canvas.drawPath(p, paint);
    }
}