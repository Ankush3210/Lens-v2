package com.ankush.offlinelens;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ImageView ivPreview;
    private TextView tvStatus, tvTranslated, tvOriginal;
    private MaterialButton btnSwapLang;

    private boolean englishToHindi = true;
    private Uri currentImageUri = null;
    private TextRecognizer latinRecognizer;
    private TextRecognizer devanagariRecognizer;
    private Translator translator;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    currentImageUri = uri;
                    processImage(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        ivPreview = findViewById(R.id.ivPreview);
        tvStatus = findViewById(R.id.tvStatus);
        tvTranslated = findViewById(R.id.tvTranslated);
        tvOriginal = findViewById(R.id.tvOriginal);
        btnSwapLang = findViewById(R.id.btnSwapLang);

        latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        devanagariRecognizer = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        rebuildTranslator();

        findViewById(R.id.btnPickImage).setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        btnSwapLang.setOnClickListener(v -> {
            englishToHindi = !englishToHindi;
            btnSwapLang.setText(englishToHindi ? "EN -> HI" : "HI -> EN");
            rebuildTranslator();
            if (currentImageUri != null) {
                processImage(currentImageUri);
            }
        });

        findViewById(R.id.btnDownloadModels).setOnClickListener(v -> downloadOfflineModels());

        findViewById(R.id.btnCopy).setOnClickListener(v -> {
            String out = tvTranslated.getText().toString();
            if (!out.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Translated Text", out));
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
            }
        });

        handleIncomingShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingShare(intent);
    }

    private void handleIncomingShare(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri uri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            }
            if (uri != null) {
                currentImageUri = uri;
                processImage(uri);
            }
        }
    }

    private void rebuildTranslator() {
        if (translator != null) {
            translator.close();
        }
        String src = englishToHindi ? TranslateLanguage.ENGLISH : TranslateLanguage.HINDI;
        String dst = englishToHindi ? TranslateLanguage.HINDI : TranslateLanguage.ENGLISH;
        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(dst)
                .build();
        translator = Translation.getClient(options);
    }

    private void downloadOfflineModels() {
        tvStatus.setText("Downloading offline EN/HI dictionary (~30 MB)...");
        DownloadConditions conditions = new DownloadConditions.Builder().build();
        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused -> {
                    tvStatus.setText("Offline dictionary ready");
                    Toast.makeText(this, "Offline language pack downloaded", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> tvStatus.setText("Download failed: connect to internet once"));
    }

    private void processImage(Uri uri) {
        ivPreview.setVisibility(View.VISIBLE);
        ivPreview.setImageURI(uri);
        tvStatus.setText("Reading text offline...");

        try {
            InputImage image = InputImage.fromFilePath(this, uri);
            TextRecognizer activeOcr = englishToHindi ? latinRecognizer : devanagariRecognizer;
            activeOcr.process(image)
                    .addOnSuccessListener(visionText -> {
                        String raw = visionText.getText().trim();
                        tvOriginal.setText(raw);
                        if (raw.isEmpty()) {
                            tvTranslated.setText("No readable text found in image.");
                            tvStatus.setText("Done");
                        } else {
                            translateLinesOffline(visionText);
                        }
                    })
                    .addOnFailureListener(e -> tvStatus.setText("OCR failed: " + e.getMessage()));
        } catch (Exception e) {
            tvStatus.setText("Unable to open image");
        }
    }

    private void translateLinesOffline(Text visionText) {
        tvStatus.setText("Translating offline...");
        DownloadConditions conditions = new DownloadConditions.Builder().build();
        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused -> {
                    List<Text.TextBlock> blocks = visionText.getTextBlocks();
                    if (blocks.isEmpty()) {
                        tvTranslated.setText(visionText.getText());
                        tvStatus.setText("Done");
                        return;
                    }
                    List<String> results = new ArrayList<>();
                    translateBlockRecursive(blocks, 0, results);
                })
                .addOnFailureListener(e -> tvStatus.setText("Tap 'Offline Pack' once with internet to download dictionary"));
    }

    private void translateBlockRecursive(List<Text.TextBlock> blocks, int index, List<String> results) {
        if (index >= blocks.size()) {
            StringBuilder fullTextBuilder = new StringBuilder();
            for (String line : results) {
                fullTextBuilder.append(line).append("\n");
            }
            tvTranslated.setText(fullTextBuilder.toString().trim());
            tvStatus.setText("Translated 100% Offline");
            return;
        }
        String blockText = blocks.get(index).getText();
        translator.translate(blockText)
                .addOnSuccessListener(translated -> {
                    results.add(translated);
                    translateBlockRecursive(blocks, index + 1, results);
                })
                .addOnFailureListener(e -> {
                    results.add(blockText);
                    translateBlockRecursive(blocks, index + 1, results);
                });
    }

    @Override
    protected void onDestroy() {
        if (latinRecognizer != null) latinRecognizer.close();
        if (devanagariRecognizer != null) devanagariRecognizer.close();
        if (translator != null) translator.close();
        super.onDestroy();
    }
}
