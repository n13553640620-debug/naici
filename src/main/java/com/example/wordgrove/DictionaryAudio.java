package com.example.wordgrove;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Downloads word pronunciation MP3 files from an online dictionary and caches
 * them locally. Falls back to the system TTS if the download or playback fails.
 */
public class DictionaryAudio {
    private static final String TAG = "WordAudio";
    private static final String BASE_URL = "https://dict.youdao.com/dictvoice?type=2&audio=";

    public interface Fallback {
        void onFallback(String word);
    }

    private final Context context;
    private final Fallback fallback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private MediaPlayer player;
    private String currentWord;
    private int generation = 0;
    private boolean loading = false;
    private boolean released = false;

    public DictionaryAudio(Context context, Fallback fallback) {
        this.context = context.getApplicationContext();
        this.fallback = fallback;
    }

    public void playNow(String word) {
        if (word == null || word.isEmpty()) {
            return;
        }
        post(() -> {
            queue.clear();
            generation++;
            stopPlayer();
            loading = false;
            queue.add(word);
            playNext();
        });
    }

    public void enqueue(String word) {
        if (word == null || word.isEmpty()) {
            return;
        }
        post(() -> {
            if (word.equals(currentWord) || queue.contains(word)) {
                return;
            }
            queue.add(word);
            playNext();
        });
    }

    private void playNext() {
        if (released || player != null || loading) {
            return;
        }
        String word = queue.pollFirst();
        if (word == null) {
            currentWord = null;
            return;
        }
        currentWord = word;
        loading = true;
        final int gen = generation;
        executor.execute(() -> prepare(word, gen));
    }

    private void prepare(String word, int gen) {
        File file = cacheFile(word);
        boolean ok = true;
        try {
            if (!file.exists() || file.length() < 512) {
                download(word, file);
            }
        } catch (Exception e) {
            Log.w(TAG, "download failed for " + word + ": " + e.getMessage());
            ok = false;
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
        final boolean success = ok;
        mainHandler.post(() -> {
            if (released || gen != generation) {
                return;
            }
            loading = false;
            if (!success) {
                currentWord = null;
                fallback.onFallback(word);
                playNext();
                return;
            }
            MediaPlayer mp = null;
            try {
                mp = new MediaPlayer();
                mp.setDataSource(file.getAbsolutePath());
                mp.setOnCompletionListener(m -> onFinished());
                mp.setOnErrorListener((m, what, extra) -> {
                    onFailed(word);
                    return true;
                });
                mp.prepare();
                mp.start();
                player = mp;
            } catch (Exception e) {
                if (mp != null) {
                    mp.release();
                }
                Log.w(TAG, "play failed for " + word + ": " + e.getMessage());
                onFailed(word);
            }
        });
    }

    private void onFinished() {
        post(() -> {
            stopPlayer();
            currentWord = null;
            playNext();
        });
    }

    private void onFailed(String word) {
        post(() -> {
            stopPlayer();
            currentWord = null;
            fallback.onFallback(word);
            playNext();
        });
    }

    private void stopPlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
    }

    private void download(String word, File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        URL url = new URL(BASE_URL + URLEncoder.encode(word, "UTF-8"));
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(file)) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
            }
        } finally {
            connection.disconnect();
        }
        if (file.length() < 512) {
            throw new IOException("empty audio file");
        }
    }

    private File cacheFile(String word) {
        File dir = new File(context.getCacheDir(), "dict_audio");
        String safe = word.toLowerCase(Locale.US).replaceAll("[^a-z0-9_-]", "_");
        return new File(dir, safe + ".mp3");
    }

    private void post(Runnable action) {
        mainHandler.post(() -> {
            if (!released) {
                action.run();
            }
        });
    }

    public void release() {
        released = true;
        mainHandler.post(() -> {
            queue.clear();
            stopPlayer();
        });
        executor.shutdownNow();
    }
}
