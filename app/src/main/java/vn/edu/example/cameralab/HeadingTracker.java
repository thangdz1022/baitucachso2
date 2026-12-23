package vn.edu.example.cameralab;

import android.hardware.SensorManager;

public class HeadingTracker {

    private static final float SMOOTHING = 0.15f;

    private final float[] rotation = new float[9];
    private final float[] orientation = new float[3];
    private float heading;
    private boolean ready = false;

    public float update(float[] rotationVector) {
        SensorManager.getRotationMatrixFromVector(rotation, rotationVector);
        SensorManager.getOrientation(rotation, orientation);
        float target = ((float) Math.toDegrees(orientation[0]) + 360f) % 360f;
        if (!ready) {
            heading = target;
            ready = true;
        } else {
            float delta = ((target - heading + 540f) % 360f) - 180f;
            heading = (heading + SMOOTHING * delta + 360f) % 360f;
        }
        return heading;
    }
}
