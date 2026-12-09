package com.ankush.offlinelens;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private ZoomLensView zoomLensView;
    private LinearLayout emptyContainer, progressOverlay, bottomControls;
    private TextView tvStatus;
    private Spinner spinnerSource, spinnerTarget;
    private MaterialButtonToggleGroup toggleView;

    private Bitmap originalBitmap;
    private Bitmap translatedBitmap;
    private String lastTranslatedFullText = "";
    private TextToSpeech tts;
    private SharedPreferences prefs;

    // Supported Languages (Code + Display Name)
    private final List<LanguageItem> allLanguages = Arrays.asList(
            new LanguageItem(TranslateLanguage.ENGLISH, "English"),
            new LanguageItem(TranslateLanguage.HINDI, "Hindi (हिन्दी)"),
            new LanguageItem(TranslateLanguage.BENGALI, "Bengali (বাংলা)"),
            new LanguageItem(TranslateLanguage.MARATHI, "Marathi (मराठी)"),
            new LanguageItem(TranslateLanguage.TAMIL, "Tamil (தமிழ்)"),
            new LanguageItem(TranslateLanguage.TELUGU, "Telugu (తెలుగు)"),
            new LanguageItem(TranslateLanguage.GUJARATI, "Gujarati (ગુજરાતી)"),
            new LanguageItem(TranslateLanguage.KANNADA, "Kannada (ಕನ್ನಡ)"),
            new LanguageItem(TranslateLanguage.URDU, "Urdu (اردو)"),
            new LanguageItem(TranslateLanguage.SPANISH, "Spanish (Español)"),
            new LanguageItem(TranslateLanguage.FRENCH, "French (Français)"),
            new LanguageItem(TranslateLanguage.GERMAN, "German (Deutsch)"),
            new LanguageItem(TranslateLanguage.JAPANESE, "Japanese (日本語)"),
            new LanguageItem(TranslateLanguage.KOREAN, "Korean (한국어)"),
            new LanguageItem(TranslateLanguage.CHINESE, "Chinese (中文)"),
            new LanguageItem(TranslateLanguage.ARABIC, "Arabic (العربية)"),
            new LanguageItem(TranslateLanguage.RUSSIAN, "Russian (Русский)")
    );

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) loadImageFromUri(uri);
            });

    private final ActivityResultLauncher<Void> takePhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicturePreview(), bitmap -> {
                if (bitmap != null) {
                    originalBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true);
                    processLoadedBitmap();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences("offline_lens_prefs", MODE_PRIVATE);
        boolean isDark = prefs.getBoolean("dark_mode", true);
        AppCompatDelegate.setDefaultNightMode(isDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        zoomLensView = findViewById(R.id.zoomLensView);
        emptyContainer = findViewById(R.id.emptyContainer);
        progressOverlay = findViewById(R.id.progressOverlay);
        bottomControls = findViewById(R.id.bottomControls);
        tvStatus = findViewById(R.id.tvStatus);
        spinnerSource = findViewById(R.id.spinnerSource);
        spinnerTarget = findViewById(R.id.spinnerTarget);
        toggleView = findViewById(R.id.toggleView);

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("hi", "IN"));
            }
        });

        setupSpinners();
        setupButtons();

        // Pre-cache English & Hindi packs quietly if online on first launch
        preCacheDefaultPacks();

        // Handle Screenshot shared directly from Gallery / Screenshot popup
        handleIncomingShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingShareIntent(intent);
    }

    private void handleIncomingShareIntent(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null) {
            if (intent.getType().startsWith("image/")) {
                Uri imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (imageUri != null) {
                    loadImageFromUri(imageUri);
                }
            }
        }
    }

    private void setupSpinners() {
        List<String> sourceNames = new ArrayList<>();
        sourceNames.add("Auto Detect");
        for (LanguageItem l : allLanguages) sourceNames.add(l.name);

        List<String> targetNames = new ArrayList<>();
        for (LanguageItem l : allLanguages) targetNames.add(l.name);

        ArrayAdapter<String> srcAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, sourceNames);
        ArrayAdapter<String> tgtAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, targetNames);

        spinnerSource.setAdapter(srcAdapter);
        spinnerTarget.setAdapter(tgtAdapter);

        // Default: Auto Detect -> Hindi
        spinnerSource.setSelection(0);
        spinnerTarget.setSelection(1);

        AdapterView.OnItemSelectedListener reRunListener = new AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (first) { first = false; return; }
                if (originalBitmap != null) processLoadedBitmap();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        };
        spinnerSource.setOnItemSelectedListener(reRunListener);
        spinnerTarget.setOnItemSelectedListener(reRunListener);
    }

    private void setupButtons() {
        findViewById(R.id.btnTheme).setOnClickListener(v -> {
            boolean currentlyDark = prefs.getBoolean("dark_mode", true);
            boolean nextDark = !currentlyDark;
            prefs.edit().putBoolean("dark_mode", nextDark).apply();
            AppCompatDelegate.setDefaultNightMode(nextDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        });

        findViewById(R.id.btnPacks).setOnClickListener(v -> openLanguagePackSheet());
        findViewById(R.id.btnPickEmpty).setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        findViewById(R.id.btnCameraEmpty).setOnClickListener(v -> takePhotoLauncher.launch(null));
        findViewById(R.id.btnNewImage).setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        findViewById(R.id.btnSwap).setOnClickListener(v -> {
            int srcPos = spinnerSource.getSelectedItemPosition();
            int tgtPos = spinnerTarget.getSelectedItemPosition();
            if (srcPos > 0) {
                spinnerSource.setSelection(tgtPos + 1);
                spinnerTarget.setSelection(srcPos - 1);
            } else {
                // Swap Auto->Hindi into Auto->English
                spinnerTarget.setSelection(tgtPos == 1 ? 0 : 1);
            }
        });

        toggleView.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btnModeTranslated && translatedBitmap != null) {
                zoomLensView.setImageBitmap(translatedBitmap);
            } else if (checkedId == R.id.btnModeOriginal && originalBitmap != null) {
                zoomLensView.setImageBitmap(originalBitmap);
            }
        });

        findViewById(R.id.btnCopy).setOnClickListener(v -> {
            if (lastTranslatedFullText.isEmpty()) return;
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Translated", lastTranslatedFullText));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnSpeak).setOnClickListener(v -> {
            if (lastTranslatedFullText.isEmpty()) return;
            LanguageItem target = allLanguages.get(spinnerTarget.getSelectedItemPosition());
            tts.setLanguage(new Locale(target.code));
            tts.speak(lastTranslatedFullText, TextToSpeech.QUEUE_FLUSH, null, "lens_tts");
        });

        findViewById(R.id.btnSave).setOnClickListener(v -> saveTranslatedImageToGallery());
    }

    private void preCacheDefaultPacks() {
        RemoteModelManager manager = RemoteModelManager.getInstance();
        DownloadConditions conditions = new DownloadConditions.Builder().build();
        manager.download(new TranslateRemoteModel.Builder(TranslateLanguage.ENGLISH).build(), conditions);
        manager.download(new TranslateRemoteModel.Builder(TranslateLanguage.HINDI).build(), conditions);
    }

    private void openLanguagePackSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.dialog_language_packs, null);
        RecyclerView rv = sheetView.findViewById(R.id.rvLanguagePacks);
        rv.setLayoutManager(new LinearLayoutManager(this));

        RemoteModelManager manager = RemoteModelManager.getInstance();
        manager.getDownloadedModels(TranslateRemoteModel.class).addOnSuccessListener(models -> {
            for (LanguageItem item : allLanguages) {
                item.isDownloaded = false;
                for (TranslateRemoteModel m : models) {
                    if (m.getLanguage().equals(item.code)) {
                        item.isDownloaded = true;
                        break;
                    }
                }
            }

            final LanguagePackAdapter[] adapterRef = new LanguagePackAdapter[1];
            adapterRef[0] = new LanguagePackAdapter(allLanguages, new LanguagePackAdapter.OnPackActionListener() {
                @Override
                public void onDownload(LanguageItem item, int pos) {
                    item.isDownloading = true;
                    adapterRef[0].notifyItemChanged(pos);
                    TranslateRemoteModel model = new TranslateRemoteModel.Builder(item.code).build();
                    manager.download(model, new DownloadConditions.Builder().build())
                            .addOnSuccessListener(unused -> {
                                item.isDownloading = false;
                                item.isDownloaded = true;
                                adapterRef[0].notifyItemChanged(pos);
                                Toast.makeText(MainActivity.this, item.name + " ready offline", Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                item.isDownloading = false;
                                adapterRef[0].notifyItemChanged(pos);
                                Toast.makeText(MainActivity.this, "Connect internet to download pack", Toast.LENGTH_SHORT).show();
                            });
                }

                @Override
                public void onDelete(LanguageItem item, int pos) {
                    TranslateRemoteModel model = new TranslateRemoteModel.Builder(item.code).build();
                    manager.deleteDownloadedModel(model).addOnSuccessListener(unused -> {
                        item.isDownloaded = false;
                        adapterRef[0].notifyItemChanged(pos);
                    });
                }
            });
            rv.setAdapter(adapterRef[0]);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void loadImageFromUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp == null) return;
            // Downscale ultra-tall screenshots safely to prevent OOM while keeping crisp OCR
            int maxDim = 2200;
            if (bmp.getWidth() > maxDim || bmp.getHeight() > maxDim) {
                float scale = Math.min((float) maxDim / bmp.getWidth(), (float) maxDim / bmp.getHeight());
                bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * scale), Math.round(bmp.getHeight() * scale), true);
            }
            originalBitmap = bmp.copy(Bitmap.Config.ARGB_8888, true);
            processLoadedBitmap();
        } catch (Exception e) {
            Toast.makeText(this, "Cannot read image", Toast.LENGTH_SHORT).show();
        }
    }

    private void showStatus(String msg) {
        progressOverlay.setVisibility(View.VISIBLE);
        tvStatus.setText(msg);
    }

    private void hideStatus() {
        progressOverlay.setVisibility(View.GONE);
    }

    private void processLoadedBitmap() {
        if (originalBitmap == null) return;
        emptyContainer.setVisibility(View.GONE);
        zoomLensView.setVisibility(View.VISIBLE);
        bottomControls.setVisibility(View.VISIBLE);
        zoomLensView.setImageBitmap(originalBitmap);

        showStatus("Scanning text...");
        InputImage image = InputImage.fromBitmap(originalBitmap, 0);

        // Run Latin + Devanagari + CJK OCR concurrently on-device
        TextRecognizer latinRec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        TextRecognizer devRec = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
        TextRecognizer zhRec = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        TextRecognizer jaRec = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
        TextRecognizer koRec = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());

        Task<Text> tLatin = latinRec.process(image);
        Task<Text> tDev = devRec.process(image);
        Task<Text> tZh = zhRec.process(image);
        Task<Text> tJa = jaRec.process(image);
        Task<Text> tKo = koRec.process(image);

        Tasks.whenAllComplete(tLatin, tDev, tZh, tJa, tKo).addOnSuccessListener(tasks -> {
            List<Text.Line> detectedLines = new ArrayList<>();
            StringBuilder sampleText = new StringBuilder();

            // Pick recognizer with richest text blocks (prevents duplicate overlapping boxes)
            Text bestResult = null;
            int bestScore = 0;
            for (Task<?> t : tasks) {
                if (t.isSuccessful() && t.getResult() instanceof Text) {
                    Text res = (Text) t.getResult();
                    int len = res.getText().trim().length();
                    if (len > bestScore) {
                        bestScore = len;
                        bestResult = res;
                    }
                }
            }

            if (bestResult != null) {
                for (Text.TextBlock block : bestResult.getTextBlocks()) {
                    for (Text.Line line : block.getLines()) {
                        if (line.getBoundingBox() != null && line.getText().trim().length() > 1) {
                            detectedLines.add(line);
                            sampleText.append(line.getText()).append(" ");
                        }
                    }
                }
            }

            latinRec.close(); devRec.close(); zhRec.close(); jaRec.close(); koRec.close();

            if (detectedLines.isEmpty()) {
                hideStatus();
                Toast.makeText(this, "No text found", Toast.LENGTH_SHORT).show();
                return;
            }

            int srcIdx = spinnerSource.getSelectedItemPosition();
            String targetCode = allLanguages.get(spinnerTarget.getSelectedItemPosition()).code;

            if (srcIdx == 0) {
                LanguageIdentification.getClient().identifyLanguage(sampleText.toString())
                        .addOnSuccessListener(langTag -> {
                            String resolvedSrc = TranslateLanguage.fromLanguageTag(langTag);
                            if (resolvedSrc == null) resolvedSrc = TranslateLanguage.ENGLISH;
                            String finalTarget = targetCode;
                            if (resolvedSrc.equals(finalTarget)) {
                                finalTarget = resolvedSrc.equals(TranslateLanguage.HINDI)
                                        ? TranslateLanguage.ENGLISH : TranslateLanguage.HINDI;
                            }
                            translateAndPaintLines(detectedLines, resolvedSrc, finalTarget);
                        })
                        .addOnFailureListener(e -> translateAndPaintLines(detectedLines, TranslateLanguage.ENGLISH, targetCode));
            } else {
                String srcCode = allLanguages.get(srcIdx - 1).code;
                translateAndPaintLines(detectedLines, srcCode, targetCode);
            }
        });
    }

    private void translateAndPaintLines(List<Text.Line> lines, String srcCode, String targetCode) {
        showStatus("Translating offline...");
        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(srcCode)
                .setTargetLanguage(targetCode)
                .build();
        Translator translator = Translation.getClient(options);

        translator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(unused -> {
                    List<Task<String>> trTasks = new ArrayList<>();
                    for (Text.Line line : lines) {
                        trTasks.add(translator.translate(line.getText()));
                    }

                    Tasks.whenAllComplete(trTasks).addOnSuccessListener(doneTasks -> {
                        Bitmap outBmp = originalBitmap.copy(Bitmap.Config.ARGB_8888, true);
                        Canvas canvas = new Canvas(outBmp);
                        StringBuilder fullTextBuilder = new StringBuilder();

                        for (int i = 0; i < lines.size(); i++) {
                            Text.Line line = lines.get(i);
                            String translated = line.getText();
                            if (doneTasks.get(i).isSuccessful()) {
                                translated = (String) doneTasks.get(i).getResult();
                            }
                            fullTextBuilder.append(translated).append("
");
                            drawInpaintedBox(canvas, originalBitmap, line.getBoundingBox(), translated);
                        }

                        translator.close();
                        translatedBitmap = outBmp;
                        lastTranslatedFullText = fullTextBuilder.toString().trim();
                        toggleView.check(R.id.btnModeTranslated);
                        zoomLensView.setImageBitmap(translatedBitmap);
                        hideStatus();
                    });
                })
                .addOnFailureListener(e -> {
                    translator.close();
                    hideStatus();
                    Toast.makeText(this, "Download language pack in Packs first", Toast.LENGTH_LONG).show();
                });
    }

    // Samples perimeter background pixels, erases original text, and auto-fits translated text inside box
    private void drawInpaintedBox(Canvas canvas, Bitmap src, Rect box, String text) {
        int x0 = Math.max(0, box.left - 3);
        int y0 = Math.max(0, box.top - 2);
        int x1 = Math.min(src.getWidth() - 1, box.right + 3);
        int y1 = Math.min(src.getHeight() - 1, box.bottom + 2);
        int w = x1 - x0;
        int h = y1 - y0;
        if (w <= 4 || h <= 4) return;

        long rSum = 0, gSum = 0, bSum = 0;
        int count = 0;
        int stepX = Math.max(1, w / 10);
        int stepY = Math.max(1, h / 6);

        for (int x = x0; x <= x1; x += stepX) {
            int cTop = src.getPixel(x, y0);
            int cBot = src.getPixel(x, y1);
            rSum += Color.red(cTop) + Color.red(cBot);
            gSum += Color.green(cTop) + Color.green(cBot);
            bSum += Color.blue(cTop) + Color.blue(cBot);
            count += 2;
        }
        for (int y = y0; y <= y1; y += stepY) {
            int cLeft = src.getPixel(x0, y);
            int cRight = src.getPixel(x1, y);
            rSum += Color.red(cLeft) + Color.red(cRight);
            gSum += Color.green(cLeft) + Color.green(cRight);
            bSum += Color.blue(cLeft) + Color.blue(cRight);
            count += 2;
        }

        int r = (int) (rSum / Math.max(1, count));
        int g = (int) (gSum / Math.max(1, count));
        int b = (int) (bSum / Math.max(1, count));

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.rgb(r, g, b));
        canvas.drawRoundRect(new RectF(x0, y0, x1, y1), 6f, 6f, bgPaint);

        double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        int fgColor = luminance > 0.55 ? Color.parseColor("#0F172A") : Color.WHITE;

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(fgColor);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        float textSize = Math.max(11f, Math.min(48f, h * 0.72f));
        StaticLayout layout = null;

        while (textSize >= 9f) {
            tp.setTextSize(textSize);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), tp, Math.max(10, w - 6))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.05f)
                    .setIncludePad(false)
                    .build();
            if (layout.getHeight() <= h + 4) break;
            textSize -= 1f;
        }

        if (layout != null) {
            canvas.save();
            float dy = y0 + Math.max(1f, (h - layout.getHeight()) / 2f);
            canvas.translate(x0 + 3f, dy);
            layout.draw(canvas);
            canvas.restore();
        }
    }

    private void saveTranslatedImageToGallery() {
        if (translatedBitmap == null) return;
        String filename = "Lens_" + System.currentTimeMillis() + ".png";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/OfflineLens");
        }
        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri != null) {
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                translatedBitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                Toast.makeText(this, "Saved to Pictures/OfflineLens", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
