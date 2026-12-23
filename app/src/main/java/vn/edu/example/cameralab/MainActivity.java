package vn.edu.example.cameralab;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.TorchState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.example.cameralab.databinding.ActivityMainBinding;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final String TAG = "CameraLab";
    private static final float SHAKE_THRESHOLD_G = 2.5f;
    private static final long SHAKE_GAP_MS = 1000;
    private static final long VIBRATE_MS = 80;

    private ActivityMainBinding binding;
    private ImageCapture imageCapture;
    private Camera camera;
    private CameraSelector selector = CameraSelector.DEFAULT_BACK_CAMERA;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastShake = 0;
    private ExecutorService cameraExecutor;

    private final ActivityResultLauncher<String[]> requestPermissions =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    this::onPermissionResult);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        cameraExecutor = Executors.newSingleThreadExecutor();
        setupListeners();

        checkAndStart();
    }

    private void setupListeners() {
        binding.btnCapture.setOnClickListener(v -> takePhoto());
        binding.btnSwitch.setOnClickListener(v -> switchCamera());
        binding.btnTorch.setOnClickListener(v -> toggleTorch());
        binding.btnSensor.setOnClickListener(v ->
                startActivity(new Intent(this, SensorActivity.class)));
        binding.btnCompass.setOnClickListener(v ->
                startActivity(new Intent(this, CompassActivity.class)));
        binding.btnSettings.setOnClickListener(v -> openSettings());
    }

    private void setCameraButtonsEnabled(boolean enabled) {
        binding.btnCapture.setEnabled(enabled);
        binding.btnSwitch.setEnabled(enabled);
        binding.btnTorch.setEnabled(enabled);
        binding.btnSettings.setVisibility(enabled ? View.GONE : View.VISIBLE);
    }

    private void openSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding.btnSettings.getVisibility() == View.VISIBLE && hasAllPermissions()) {
            setCameraButtonsEnabled(true);
            startCamera();
        }
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensorManager.unregisterListener(this);
    }

    private String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            return new String[]{Manifest.permission.CAMERA,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE};
        }
        return new String[]{Manifest.permission.CAMERA};
    }

    private boolean hasAllPermissions() {
        for (String p : requiredPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private boolean needRationale() {
        for (String p : requiredPermissions()) {
            if (shouldShowRequestPermissionRationale(p)) {
                return true;
            }
        }
        return false;
    }

    private void checkAndStart() {
        if (hasAllPermissions()) {
            setCameraButtonsEnabled(true);
            startCamera();
        } else if (needRationale()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.permission_title)
                    .setMessage(R.string.permission_message)
                    .setPositiveButton(R.string.agree,
                            (d, w) -> requestPermissions.launch(requiredPermissions()))
                    .setNegativeButton(R.string.cancel, (d, w) -> showPermissionDenied())
                    .show();
        } else {
            requestPermissions.launch(requiredPermissions());
        }
    }

    private void onPermissionResult(Map<String, Boolean> result) {
        boolean allGranted = true;
        for (String p : requiredPermissions()) {
            if (!Boolean.TRUE.equals(result.get(p))) {
                allGranted = false;
                break;
            }
        }
        if (allGranted) {
            setCameraButtonsEnabled(true);
            startCamera();
        } else {
            showPermissionDenied();
        }
    }

    private void showPermissionDenied() {
        Snackbar.make(binding.getRoot(), R.string.permission_denied, Snackbar.LENGTH_LONG)
                .setAction(R.string.open_settings, v -> openSettings())
                .show();
        setCameraButtonsEnabled(false);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyzeFrame);
                provider.unbindAll();
                camera = provider.bindToLifecycle(this, selector, preview, imageCapture, analysis);
            } catch (ExecutionException | InterruptedException | IllegalArgumentException e) {
                Log.e(TAG, "Không mở được camera", e);
                camera = null;
                imageCapture = null;
                if (selector == CameraSelector.DEFAULT_FRONT_CAMERA) {
                    selector = CameraSelector.DEFAULT_BACK_CAMERA;
                    startCamera();
                } else {
                    Toast.makeText(this, R.string.no_camera, Toast.LENGTH_SHORT).show();
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeFrame(@NonNull ImageProxy image) {
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        long sum = 0;
        int count = 0;
        for (int i = buffer.position(); i < buffer.limit(); i += 16) {
            sum += buffer.get(i) & 0xFF;
            count++;
        }
        image.close();
        if (count > 0) {
            int brightness = (int) (sum / count);
            runOnUiThread(() ->
                    binding.tvBrightness.setText(getString(R.string.brightness_format, brightness)));
        }
    }

    private void switchCamera() {
        if (!hasAllPermissions()) {
            return;
        }
        selector = (selector == CameraSelector.DEFAULT_BACK_CAMERA)
                ? CameraSelector.DEFAULT_FRONT_CAMERA
                : CameraSelector.DEFAULT_BACK_CAMERA;
        startCamera();
    }

    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            Toast.makeText(this, R.string.no_flash, Toast.LENGTH_SHORT).show();
            return;
        }
        Integer state = camera.getCameraInfo().getTorchState().getValue();
        camera.getCameraControl().enableTorch(state == null || state != TorchState.ON);
    }

    @SuppressWarnings("deprecation")
    private ImageCapture.OutputFileOptions buildOutputOptions() {
        String name = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/CameraLab");
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_PICTURES), "CameraLab");
            if (!dir.exists() && !dir.mkdirs()) {
                Log.e(TAG, "Không tạo được thư mục " + dir);
            }
            values.put(MediaStore.MediaColumns.DATA, new File(dir, name + ".jpg").getAbsolutePath());
        }
        return new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(),
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values).build();
    }

    private void takePhoto() {
        if (!hasAllPermissions()) {
            showPermissionDenied();
            return;
        }
        if (imageCapture == null) {
            return;
        }
        imageCapture.takePicture(buildOutputOptions(), ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults r) {
                        String msg = getString(R.string.saved_format, String.valueOf(r.getSavedUri()));
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException e) {
                        Log.e(TAG, "Lỗi chụp ảnh: " + e.getImageCaptureError(), e);
                        Toast.makeText(MainActivity.this, R.string.capture_error,
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) {
            return;
        }
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];
        binding.tvXyz.setText(String.format(Locale.US, "x=%.1f  y=%.1f  z=%.1f", x, y, z));
        detectShake(x, y, z);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void detectShake(float x, float y, float z) {
        float gX = x / SensorManager.GRAVITY_EARTH;
        float gY = y / SensorManager.GRAVITY_EARTH;
        float gZ = z / SensorManager.GRAVITY_EARTH;
        double gForce = Math.sqrt(gX * gX + gY * gY + gZ * gZ);
        long now = SystemClock.elapsedRealtime();
        if (gForce > SHAKE_THRESHOLD_G && now - lastShake > SHAKE_GAP_MS) {
            lastShake = now;
            onShake();
        }
    }

    private void onShake() {
        if (imageCapture == null) {
            return;
        }
        vibrate();
        takePhoto();
    }

    @SuppressWarnings("deprecation")
    private void vibrate() {
        Vibrator vibrator;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager =
                    (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = manager == null ? null : manager.getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(VIBRATE_MS,
                    VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vibrator.vibrate(VIBRATE_MS);
        }
    }
}
