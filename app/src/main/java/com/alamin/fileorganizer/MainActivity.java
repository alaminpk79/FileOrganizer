package com.alamin.fileorganizer;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public class MainActivity extends Activity {
    private TextView status;
    private Button organize, undo;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 96, 48, 48);
        organize = new Button(this);
        organize.setText("Organize Now");
        undo = new Button(this);
        undo.setText("Undo (আগের জায়গায় ফেরত)");
        status = new TextView(this);
        status.setTextSize(18);
        box.addView(organize);
        box.addView(undo);
        box.addView(status);
        setContentView(box);
        organize.setOnClickListener(v -> { if (allowed()) preview(); });
        undo.setOnClickListener(v -> { if (allowed()) run(this::undoMoves); });
    }

    private boolean allowed() {
        if (Build.VERSION.SDK_INT >= 30) {
            if (Environment.isExternalStorageManager()) return true;
            startActivity(new Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + getPackageName())));
            return false;
        }
        String p = Manifest.permission.WRITE_EXTERNAL_STORAGE;
        if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{p}, 1);
        return false;
    }

    private void run(Runnable job) {
        organize.setEnabled(false);
        undo.setEnabled(false);
        status.setText("কাজ চলছে...");
        new Thread(job).start();
    }

    private void done(String text) {
        runOnUiThread(() -> {
            organize.setEnabled(true);
            undo.setEnabled(true);
            status.setText(text);
        });
    }

    private void preview() {
        run(() -> {
            List<File> list = new ArrayList<>();
            scan(Environment.getExternalStorageDirectory(), list);
            Map<String, Integer> count = new TreeMap<>();
            for (File f : list) count.merge(type(f.getName()), 1, Integer::sum);
            String info = "মোট " + list.size() + "টি ফাইল সরবে\n" + count;
            done(info);
            runOnUiThread(() -> {
                if (list.isEmpty() || isFinishing()) return;
                new AlertDialog.Builder(this)
                    .setTitle("ফাইল সরাবো?")
                    .setMessage(info)
                    .setPositiveButton("হ্যাঁ", (d, w) -> run(() -> move(list)))
                    .setNegativeButton("না", null)
                    .show();
            });
        });
    }

    private void scan(File dir, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith(".") || n.contains("\t") || n.contains("\n")) continue;
            if (f.isDirectory()) {
                if (n.equals("Android") || n.equals("Organized")) continue;
                if (new File(f, ".nomedia").exists()) continue;
                scan(f, out);
            } else if (type(n) != null) {
                out.add(f);
            }
        }
    }

    private String type(String name) {
        String e = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (has("jpg jpeg png gif webp heic bmp", e)) return "Pictures";
        if (has("mp4 mkv 3gp mov avi webm", e)) return "Videos";
        if (has("mp3 m4a wav aac ogg opus flac amr", e)) return "Audio";
        if (has("pdf doc docx xls xlsx ppt pptx txt", e)) return "Documents";
        if (has("zip rar 7z apk", e)) return "Others";
        return null;
    }

    private boolean has(String all, String e) {
        return Arrays.asList(all.split(" ")).contains(e);
    }

    private File log() {
        return new File(getFilesDir(), "moves.txt");
    }

    private void move(List<File> list) {
        File root = new File(Environment.getExternalStorageDirectory(), "Organized");
        int ok = 0;
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(log(), true), StandardCharsets.UTF_8)) {
            for (File f : list) {
                File dir = new File(root, type(f.getName()));
                dir.mkdirs();
                File to = new File(dir, f.getName());
                for (int i = 1; to.exists(); i++) to = new File(dir, i + "_" + f.getName());
                if (f.renameTo(to)) {
                    w.write(f.getAbsolutePath() + "\t" + to.getAbsolutePath() + "\n");
                    w.flush();
                    refresh(f, to);
                    ok++;
                }
            }
        } catch (IOException ex) {
            done("সমস্যা: " + ex.getMessage());
            return;
        }
        done(ok + "টি সরানো হয়েছে, " + (list.size() - ok) + "টি সরানো যায়নি");
    }

    private void undoMoves() {
        try {
            if (!log().exists()) { done("ফেরানোর কিছু নেই"); return; }
            List<String> lines = Files.readAllLines(log().toPath());
            List<String> left = new ArrayList<>();
            int ok = 0;
            for (int i = lines.size() - 1; i >= 0; i--) {
                String[] p = lines.get(i).split("\t");
                if (p.length != 2) continue;
                File from = new File(p[0]), to = new File(p[1]);
                if (!to.exists()) continue;
                from.getParentFile().mkdirs();
                if (!from.exists() && to.renameTo(from)) {
                    refresh(to, from);
                    ok++;
                } else {
                    left.add(0, lines.get(i));
                }
            }
            Files.write(log().toPath(), left);
            done(ok + "টি ফাইল আগের জায়গায় ফেরত গেছে");
        } catch (IOException ex) {
            done("সমস্যা: " + ex.getMessage());
        }
    }

    private void refresh(File a, File b) {
        MediaScannerConnection.scanFile(this,
            new String[]{a.getAbsolutePath(), b.getAbsolutePath()}, null, null);
    }
}
