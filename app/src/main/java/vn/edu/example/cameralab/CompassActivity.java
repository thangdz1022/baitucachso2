package vn.edu.example.cameralab;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import vn.edu.example.cameralab.databinding.ActivityCompassBinding;

public class CompassActivity extends AppCompatActivity implements SensorEventListener {

    private final HeadingTracker tracker = new HeadingTracker();
    private ActivityCompassBinding binding;
    private SensorManager sensorManager;
    private Sensor rotationSensor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCompassBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);

        if (rotationSensor == null) {
            binding.tvHeading.setText(R.string.no_rotation);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensorManager.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) {
            return;
        }
        float heading = tracker.update(event.values);
        binding.tvNeedle.setRotation(-heading);
        binding.tvHeading.setText(getString(R.string.heading_format, Math.round(heading) % 360));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
