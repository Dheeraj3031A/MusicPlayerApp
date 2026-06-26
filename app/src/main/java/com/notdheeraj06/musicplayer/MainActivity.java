package com.notdheeraj06.musicplayer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.documentfile.provider.DocumentFile;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Build;
import android.Manifest;
import android.content.pm.PackageManager;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.appbar.MaterialToolbar;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity implements ServiceConnection {

    private static final int REQ_PICK_FOLDER = 1001;
    private static final String PREFS = "music_prefs";
    private static final String KEY_FOLDER_URI = "folder_uri";

    private MusicService musicService;
    private boolean isBound = false;

    private RecyclerView recyclerSongs;
    private TextView txtTitle;
    private SeekBar seekBar;
    private ImageButton btnPlayPause;
    private SongsAdapter adapter;

    private final List<Song> songs = new ArrayList<>();
    private final Handler handler = new Handler();

    private final Runnable updateSeekRunnable = new Runnable() {
        @Override
        public void run() {
            if (isBound && musicService != null && musicService.isPlaying()) {
                seekBar.setMax(musicService.getDuration());
                seekBar.setProgress(musicService.getCurrentPosition());
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        DynamicColors.applyToActivitiesIfAvailable(getApplication());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        recyclerSongs = findViewById(R.id.recyclerSongs);
        txtTitle = findViewById(R.id.txtTitle);
        seekBar = findViewById(R.id.seekBar);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        ImageButton btnNext = findViewById(R.id.btnNext);
        ImageButton btnPrev = findViewById(R.id.btnPrev);
        ImageButton btnShuffle = findViewById(R.id.btnShuffle);
        ImageButton btnRepeat = findViewById(R.id.btnRepeat);

        adapter = new SongsAdapter(songs, position -> {
            if (isBound) musicService.playSong(position);
        });
        recyclerSongs.setLayoutManager(new LinearLayoutManager(this));
        recyclerSongs.setAdapter(adapter);

        btnPlayPause.setOnClickListener(v -> {
            if (isBound) {
                if (musicService.isPlaying()) musicService.pause();
                else musicService.resume();
            }
        });
        btnNext.setOnClickListener(v -> { if (isBound) musicService.playNext(); });
        btnPrev.setOnClickListener(v -> { if (isBound) musicService.playPrevious(); });
        btnShuffle.setOnClickListener(v -> { if (isBound) musicService.toggleShuffle(); });
        btnRepeat.setOnClickListener(v -> { if (isBound) musicService.toggleRepeat(); });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && isBound) {
                    musicService.seekTo(progress);
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        btnShuffle.setOnClickListener(v -> {
            if (isBound) {
                musicService.toggleShuffle();
                Toast.makeText(this, "Shuffle " + (musicService.isShuffle() ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
            }
        });
        btnRepeat.setOnClickListener(v -> {
            if (isBound) {
                musicService.toggleRepeat();
                int mode = musicService.getRepeatMode();
                String text = (mode == 0) ? "Repeat OFF" : (mode == 1) ? "Repeat ONE" : "Repeat ALL";
                Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            }
        });

        Intent intent = new Intent(this, MusicService.class);
        startService(intent);
        bindService(intent, this, Context.BIND_AUTO_CREATE);

        loadSavedFolder();
        handler.post(updateSeekRunnable);
        checkNotificationPermission();
    }

    private void checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1002);
            }
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        MusicService.MusicBinder musicBinder = (MusicService.MusicBinder) binder;
        musicService = musicBinder.getService();
        isBound = true;
        musicService.setSongs(songs);
        musicService.setSongChangedListener((song, isPlaying) -> {
            txtTitle.setText(song.getTitle());
            btnPlayPause.setImageResource(isPlaying ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        });

        if (musicService.isPlaying() && musicService.getCurrentSong() != null) {
            txtTitle.setText(musicService.getCurrentSong().getTitle());
            btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        isBound = false;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_choose_folder) {
            pickFolder();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void loadSavedFolder() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        String folderUriString = sp.getString(KEY_FOLDER_URI, null);
        if (folderUriString != null) {
            try {
                Uri uri = Uri.parse(folderUriString);
                boolean hasPerm = false;
                for (android.content.UriPermission p : getContentResolver().getPersistedUriPermissions()) {
                    if (p.getUri().equals(uri)) {
                        hasPerm = true;
                        break;
                    }
                }
                if (hasPerm) loadSongsFromFolder(uri);
            } catch (Exception e) { e.printStackTrace(); }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private void loadSongsFromFolder(Uri treeUri) {
        songs.clear();
        DocumentFile root = DocumentFile.fromTreeUri(this, treeUri);
        if (root != null && root.isDirectory()) {
            for (DocumentFile file : root.listFiles()) {
                if (file.isFile()) {
                    String name = file.getName();
                    if (name != null && isAudioFile(name)) {
                        songs.add(new Song(name, file.getUri()));
                    }
                }
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (isBound) musicService.setSongs(songs);
        if (songs.isEmpty()) Toast.makeText(this, "No audio files found", Toast.LENGTH_SHORT).show();
    }

    private boolean isAudioFile(String name) {
        name = name.toLowerCase();
        return name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".flac") || 
               name.endsWith(".aac") || name.endsWith(".ogg") || name.endsWith(".m4a");
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent, REQ_PICK_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FOLDER && resultCode == RESULT_OK && data != null) {
            Uri treeUri = data.getData();
            if (treeUri != null) {
                try {
                    getContentResolver().takePersistableUriPermission(treeUri, 
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (SecurityException ignored) { }
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_FOLDER_URI, treeUri.toString()).apply();
                loadSongsFromFolder(treeUri);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isBound) {
            unbindService(this);
            isBound = false;
        }
        handler.removeCallbacks(updateSeekRunnable);
    }
}
