package com.hermesface.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener, RecognitionListener {

    private static final String TAG = "Hermesface";
    private static final String LANG = "pt-BR";
    private static final int MIC_REQUEST = 1;

    private FaceView face;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private String sessionId = "";
    private boolean listening;
    private boolean busy;
    private boolean ttsReady;
    private boolean recognizerReady;
    private boolean micGranted;
    private int retries;
    private int listenToken;
    private boolean paused;
    private AudioManager audioManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        face = new FaceView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(face, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        face.setState(FaceView.State.NEUTRAL);

        initTts();
        initRecognizer();

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            micGranted = true;
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST);
        }

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
    }

    private void initTts() {
        tts = new TextToSpeech(this, this);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            runOnUiThread(() -> {
                face.setState(FaceView.State.ERROR);
                Toast.makeText(this, R.string.tts_unavailable, Toast.LENGTH_LONG).show();
            });
            return;
        }
        int lang = tts.setLanguage(Locale.forLanguageTag(LANG));
        if (lang != TextToSpeech.LANG_AVAILABLE && lang != TextToSpeech.LANG_MISSING_DATA) {
            tts.setLanguage(Locale.getDefault());
        }
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                runOnUiThread(() -> face.setState(FaceView.State.SPEAKING));
            }

            @Override
            public void onDone(String utteranceId) {
                runOnUiThread(() -> {
                    busy = false;
                    face.setState(FaceView.State.NEUTRAL);
                    maybeStartListening();
                });
            }

            @Override
            public void onError(String utteranceId) {
                Log.e(TAG, "TTS onError");
                runOnUiThread(() -> {
                    busy = false;
                    face.setState(FaceView.State.ERROR);
                    maybeStartListening();
                });
            }
        });
        ttsReady = true;
        runOnUiThread(this::maybeStartListening);
    }

    private void initRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(this);
            recognizerReady = true;
        } else {
            recognizerReady = false;
            face.setState(FaceView.State.ERROR);
            Toast.makeText(this, R.string.asr_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == MIC_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                micGranted = true;
                maybeStartListening();
            } else {
                micGranted = false;
                face.setState(FaceView.State.ERROR);
                Toast.makeText(this, R.string.mic_denied, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void maybeStartListening() {
        if (isFinishing() || isDestroyed() || paused) return;
        if (!ttsReady || !recognizerReady || !micGranted || listening || busy) return;

        final int token = ++listenToken;
        handler.postDelayed(() -> {
            if (token == listenToken && !listening && !busy && ttsReady
                    && recognizerReady && micGranted && !paused) {
                startListening();
            }
        }, 700);
    }

    private void startListening() {
        if (listening || busy || !ttsReady || !recognizerReady || !micGranted) return;
        listening = true;
        face.setState(FaceView.State.LISTENING);

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANG);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANG);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        muteBeeps();
        try {
            recognizer.startListening(intent);
        } catch (Exception e) {
            listening = false;
            face.setState(FaceView.State.ERROR);
            handler.postDelayed(this::maybeStartListening, 1500);
        }
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        if (listening) face.setState(FaceView.State.LISTENING);
    }

    @Override
    public void onBeginningOfSpeech() {
        if (listening) face.setState(FaceView.State.LISTENING);
    }

    @Override
    public void onRmsChanged(float rmsDb) {
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
        if (listening) face.setState(FaceView.State.LISTENING);
    }

    @Override
    public void onPartialResults(Bundle partialResults) {
    }

    @Override
    public void onEvent(int eventType, Bundle params) {
    }

    @Override
    public void onResults(Bundle results) {
        unmuteBeeps();
        listening = false;
        String text = firstResult(results);
        if (text != null && !text.isEmpty()) {
            retries = 0;
            handleUserText(text);
        } else {
            face.setState(FaceView.State.ERROR);
            handler.postDelayed(this::maybeStartListening, 900);
        }
    }

    @Override
    public void onError(int error) {
        unmuteBeeps();
        listening = false;
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                face.setState(FaceView.State.ERROR);
                handler.postDelayed(this::maybeStartListening, 900);
                break;
            case SpeechRecognizer.ERROR_CLIENT:
            case SpeechRecognizer.ERROR_SERVER:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                if (++retries > 4) {
                    busy = false;
                    face.setState(FaceView.State.ERROR);
                } else {
                    handler.postDelayed(this::maybeStartListening, 1500);
                }
                break;
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                handler.postDelayed(this::maybeStartListening, 2000);
                break;
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                face.setState(FaceView.State.ERROR);
                Toast.makeText(this, R.string.asr_language, Toast.LENGTH_LONG).show();
                break;
            default:
                face.setState(FaceView.State.ERROR);
                handler.postDelayed(this::maybeStartListening, 1500);
                break;
        }
    }

    private String firstResult(Bundle results) {
        if (results == null) return "";
        List<String> guesses = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (guesses == null || guesses.isEmpty()) return "";
        String guess = guesses.get(0);
        return guess == null ? "" : guess.trim();
    }

    private void handleUserText(String text) {
        busy = true;
        face.setState(FaceView.State.THINKING);
        new Thread(() -> {
            String[] result = queryBridge(text);
            runOnUiThread(() -> {
                if (result != null && result[0] != null && !result[0].isEmpty()) {
                    if (result[1] != null && !result[1].isEmpty()) sessionId = result[1];
                    face.setState(FaceView.State.SPEAKING);
                    speak(result[0]);
                } else {
                    busy = false;
                    face.setState(FaceView.State.ERROR);
                    handler.postDelayed(this::maybeStartListening, 1800);
                }
            });
        }).start();
    }

    private void speak(String reply) {
        if (!ttsReady) {
            busy = false;
            face.setState(FaceView.State.ERROR);
            maybeStartListening();
            return;
        }
        tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "reply");
    }

    private String[] queryBridge(String message) {
        try {
            String body = new JSONObject()
                    .put("message", message)
                    .put("session_id", sessionId == null ? "" : sessionId)
                    .toString();

            HttpURLConnection conn = (HttpURLConnection) new URL(BuildConfig.BRIDGE_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(190000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Authorization", "Bearer " + BuildConfig.BRIDGE_TOKEN);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) return null;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = is.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            String response = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            JSONObject json = new JSONObject(response);
            String reply = json.optString("reply", "");
            String sid = json.optString("session_id", "");
            return new String[]{reply, sid};
        } catch (Exception e) {
            Log.e(TAG, "Falha ao consultar o bridge", e);
            return null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        unmuteBeeps();
        if (recognizer != null) {
            try {
                recognizer.cancel();
            } catch (Exception ignored) {
            }
        }
        listening = false;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
        busy = false;
        face.setState(FaceView.State.NEUTRAL);
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        handler.postDelayed(this::maybeStartListening, 700);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            try {
                recognizer.destroy();
            } catch (Exception ignored) {
            }
        }
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
        unmuteBeeps();
    }

    private void muteBeeps() {
        if (audioManager == null) return;
        audioManager.setStreamMute(AudioManager.STREAM_MUSIC, true);
        audioManager.setStreamMute(AudioManager.STREAM_SYSTEM, true);
        audioManager.setStreamMute(AudioManager.STREAM_NOTIFICATION, true);
    }

    private void unmuteBeeps() {
        if (audioManager == null) return;
        audioManager.setStreamMute(AudioManager.STREAM_MUSIC, false);
        audioManager.setStreamMute(AudioManager.STREAM_SYSTEM, false);
        audioManager.setStreamMute(AudioManager.STREAM_NOTIFICATION, false);
    }
}