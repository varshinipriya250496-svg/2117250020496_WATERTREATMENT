package com.example.wastesortingguide;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final int CAMERA_PERMISSION_REQUEST = 100;

    private PreviewView previewView;
    private TextView txtResult;
    private ImageLabeler imageLabeler;
    private ExecutorService cameraExecutor;
    private TextToSpeech textToSpeech;

    private boolean ttsReady = false;
    private volatile boolean resultLocked = false;
    private volatile int scanVersion = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_main);

        previewView = findViewById(R.id.previewView);
        txtResult = findViewById(R.id.txtResult);

        imageLabeler = ImageLabeling.getClient(
                ImageLabelerOptions.DEFAULT_OPTIONS
        );
        cameraExecutor = Executors.newSingleThreadExecutor();

        txtResult.setText("Show one waste item clearly to the camera.");

        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int languageResult = textToSpeech.setLanguage(Locale.US);
                ttsReady = languageResult != TextToSpeech.LANG_MISSING_DATA
                        && languageResult != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        Button btnSpeak = findViewById(R.id.btnSpeak);
        btnSpeak.setOnClickListener(view -> {
            if (ttsReady) {
                textToSpeech.speak(
                        txtResult.getText().toString(),
                        TextToSpeech.QUEUE_FLUSH,
                        null,
                        "waste_result"
                );
            } else {
                Toast.makeText(
                        this,
                        "Speech is not ready. Check text-to-speech settings.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });

        Button btnReset = findViewById(R.id.btnReset);
        btnReset.setOnClickListener(view -> {
            scanVersion++;
            resultLocked = false;
            txtResult.setText("Show one waste item clearly to the camera.");
        });

        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.main),
                (view, insets) -> {
                    Insets bars =
                            insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return insets;
                }
        );

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_REQUEST
            );
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);

        future.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(
                                ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                        )
                        .build();

                analysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    if (resultLocked) {
                        imageProxy.close();
                        return;
                    }

                    final int currentVersion = scanVersion;
                    android.media.Image mediaImage = imageProxy.getImage();

                    if (mediaImage == null) {
                        imageProxy.close();
                        return;
                    }

                    InputImage image = InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.getImageInfo().getRotationDegrees()
                    );

                    imageLabeler.process(image)
                            .addOnSuccessListener(labels -> {
                                if (currentVersion != scanVersion || resultLocked) {
                                    return;
                                }

                                String message = getWasteMessage(labels);

                                if (isSupportedWasteMessage(message)) {
                                    resultLocked = true;
                                }

                                runOnUiThread(() -> {
                                    if (currentVersion == scanVersion) {
                                        txtResult.setText(message);
                                    }
                                });
                            })
                            .addOnFailureListener(error ->
                                    runOnUiThread(() -> {
                                        if (currentVersion == scanVersion
                                                && !resultLocked) {
                                            txtResult.setText(
                                                    "Couldn't identify the item. Try another angle."
                                            );
                                        }
                                    })
                            )
                            .addOnCompleteListener(task -> imageProxy.close());
                });

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                );

            } catch (ExecutionException | InterruptedException error) {
                Toast.makeText(
                        this,
                        "Could not start the camera.",
                        Toast.LENGTH_LONG
                ).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private String getWasteMessage(List<ImageLabel> labels) {
        String otherLabel = "";
        boolean bottleSeen = false;

        for (ImageLabel label : labels) {
            if (label.getConfidence() < 0.30f) {
                continue;
            }

            String item = label.getText();
            String lower = item.toLowerCase(Locale.ROOT);

            if (lower.contains("banana")
                    || lower.contains("peel")
                    || lower.contains("fruit")) {
                return "Banana peel\n"
                        + "Bin: Compost\n"
                        + "Tip: Put it in a compost bin.\n"
                        + "Estimated breakdown outdoors: weeks to up to 2 years.";
            }

            if (lower.contains("glass")) {
                return "Glass bottle\n"
                        + "Bin: Glass recycling, where accepted\n"
                        + "Tip: Empty it; handle carefully and don't break it.\n"
                        + "Breakdown: It can persist for an extremely long time.";
            }

            if (lower.contains("aluminum")
                    || lower.contains("aluminium")
                    || lower.contains("can")) {
                return "Aluminium can\n"
                        + "Bin: Metal recycling\n"
                        + "Tip: Empty and rinse it.\n"
                        + "Estimated breakdown outdoors: about 200–500 years.";
            }

            if (lower.contains("cardboard")) {
                return "Cardboard\n"
                        + "Bin: Paper/cardboard recycling\n"
                        + "Tip: Flatten it and keep it dry.\n"
                        + "Estimated breakdown outdoors: about 2 months.";
            }

            if (lower.contains("paper") || lower.contains("newspaper")) {
                return "Paper\n"
                        + "Bin: Paper recycling\n"
                        + "Tip: Keep it clean and dry.\n"
                        + "Estimated breakdown outdoors: about 2–6 weeks.";
            }

            if (lower.contains("plastic")) {
                return "Plastic bottle\n"
                        + "Bin: Plastic recycling\n"
                        + "Tip: Empty and rinse it; follow local recycling rules.\n"
                        + "Estimated breakdown: about 450 years to fragment.";
            }

            if (lower.contains("bottle")) {
                bottleSeen = true;
            } else if (otherLabel.isEmpty()) {
                otherLabel = item;
            }
        }

        if (bottleSeen) {
            return "Bottle detected\n"
                    + "If plastic: use plastic recycling; empty and rinse it.\n"
                    + "Plastic bottle breakdown estimate: about 450 years to fragment.";
        }

        if (!otherLabel.isEmpty()) {
            return "Detected: " + otherLabel
                    + "\nNot recognized as a supported waste item.";
        }

        return "No clear item detected. Hold one item in view.";
    }

    private boolean isSupportedWasteMessage(String message) {
        return message.startsWith("Banana peel")
                || message.startsWith("Glass bottle")
                || message.startsWith("Aluminium can")
                || message.startsWith("Cardboard")
                || message.startsWith("Paper")
                || message.startsWith("Plastic bottle")
                || message.startsWith("Bottle detected");
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == CAMERA_PERMISSION_REQUEST
                && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else if (requestCode == CAMERA_PERMISSION_REQUEST) {
            Toast.makeText(
                    this,
                    "Camera permission is needed.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        if (imageLabeler != null) {
            imageLabeler.close();
        }

        if (textToSpeech != null) {
            textToSpeech.shutdown();
        }
    }
}