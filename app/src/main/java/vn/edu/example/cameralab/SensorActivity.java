package vn.edu.example.cameralab;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

import vn.edu.example.cameralab.databinding.ActivitySensorBinding;

public class SensorActivity extends AppCompatActivity implements SensorEventListener {

    private ActivitySensorBinding binding;
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private Sensor lightSensor;
    private final float[] gravity = new float[3];
    private boolean gravityReady = false;
    private long lastShake = 0;
    private int shakeCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySensorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);

        binding.tvShake.setText(getString(R.string.shake_format, shakeCount));

        if (accelerometer == null) {
            binding.tvXyz.setText(R.string.no_accel);
        }
        if (lightSensor == null) {
            binding.tvLight.setText(R.string.no_light);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
        if (lightSensor != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensorManager.unregisterListener(this);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_ACCELEROMETER) {
            binding.tvXyz.setText(String.format(Locale.US, "x=%.2f  y=%.2f  z=%.2f",
                    event.values[0], event.values[1], event.values[2]));
            showMotion(event.values);
        } else if (type == Sensor.TYPE_LIGHT) {
            binding.tvLight.setText(String.format(Locale.US, "%.1f lx", event.values[0]));
        }
    }

    private void showMotion(float[] values) {
        float[] linear = new float[3];
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            gravity[i] = gravityReady ? 0.8f * gravity[i] + 0.2f * values[i] : values[i];
            linear[i] = values[i] - gravity[i];
            sum += values[i] * values[i];
        }
        gravityReady = true;
        binding.tvLinear.setText(getString(R.string.linear_format,
                linear[0], linear[1], linear[2]));
        double gForce = Math.sqrt(sum) / SensorManager.GRAVITY_EARTH;
        binding.tvGForce.setText(getString(R.string.gforce_format, gForce));
        long now = SystemClock.elapsedRealtime();
        if (gForce > 2.5 && now - lastShake > 1000) {
            lastShake = now;
            shakeCount++;
            binding.tvShake.setText(getString(R.string.shake_format, shakeCount));
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
