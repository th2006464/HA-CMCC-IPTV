package io.github.th2006464.hacmcciptv;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import java.io.IOException;
import java.util.Map;

/**
 * 播放视图共用的几个操作。平时用系统的 VideoView（SurfaceView，电视盒子上最省力）；
 * 开了镜像才换成 TextureView 版：SurfaceView 不吃缩放变换，TextureView 才能翻转画面。
 * 原 APK 也是这样，平时 SurfaceRenderView，选了反转才换 TextureRenderView。
 */
interface Playback {
    View view();

    void uri(Uri uri, Map<String, String> headers);

    void start();

    void stop();

    void listen(MediaPlayer.OnPreparedListener prepared, MediaPlayer.OnInfoListener info,
            MediaPlayer.OnErrorListener error, MediaPlayer.OnCompletionListener completed);

    /** 系统 VideoView。 */
    final class SystemVideo implements Playback {
        private final android.widget.VideoView view;

        SystemVideo(Context context) {
            view = new android.widget.VideoView(context);
        }

        @Override
        public View view() {
            return view;
        }

        @Override
        public void uri(Uri uri, Map<String, String> headers) {
            view.setVideoURI(uri, headers);
        }

        @Override
        public void start() {
            view.start();
        }

        @Override
        public void stop() {
            view.stopPlayback();
        }

        @Override
        public void listen(MediaPlayer.OnPreparedListener prepared, MediaPlayer.OnInfoListener info,
                MediaPlayer.OnErrorListener error, MediaPlayer.OnCompletionListener completed) {
            view.setOnPreparedListener(prepared);
            view.setOnInfoListener(info);
            view.setOnErrorListener(error);
            view.setOnCompletionListener(completed);
        }

    }

    /** TextureView 加 MediaPlayer，只在开了镜像时使用；画面层还没准备好时等它可用再起播。 */
    final class Mirrored extends TextureView implements Playback, TextureView.SurfaceTextureListener {
        private MediaPlayer player;
        /** 交给播放器画画的这一层，播放器释放后再关。 */
        private Surface surface;
        private Uri uri;
        private Map<String, String> headers;
        /** 想播（start 过且没 stop），画面层可用并且还没有播放器时才真正打开。 */
        private boolean wanted;
        private MediaPlayer.OnPreparedListener prepared;
        private MediaPlayer.OnInfoListener info;
        private MediaPlayer.OnErrorListener error;
        private MediaPlayer.OnCompletionListener completed;

        Mirrored(Context context) {
            super(context);
            setSurfaceTextureListener(this);
        }

        @Override
        public View view() {
            return this;
        }

        @Override
        public void uri(Uri uri, Map<String, String> headers) {
            this.uri = uri;
            this.headers = headers;
        }

        @Override
        public void start() {
            wanted = true;
            open();
        }

        @Override
        public void stop() {
            wanted = false;
            release();
        }

        @Override
        public void listen(MediaPlayer.OnPreparedListener prepared, MediaPlayer.OnInfoListener info,
                MediaPlayer.OnErrorListener error, MediaPlayer.OnCompletionListener completed) {
            this.prepared = prepared;
            this.info = info;
            this.error = error;
            this.completed = completed;
        }


        private void open() {
            SurfaceTexture texture = getSurfaceTexture();
            if (!wanted || player != null || uri == null || texture == null) return;
            MediaPlayer media = new MediaPlayer();
            player = media;
            media.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            // 系统 VideoView 是准备好后自己 start，这里也得跟上，否则停在第一帧都不出。
            media.setOnPreparedListener(ready -> {
                if (media != player) return;
                media.start();
                if (prepared != null) prepared.onPrepared(ready);
            });
            media.setOnInfoListener((source, what, extra) -> media != player || (info != null && info.onInfo(source, what, extra)));
            media.setOnErrorListener((source, what, extra) -> {
                if (media != player) return true;
                return error == null || error.onError(source, what, extra);
            });
            media.setOnCompletionListener(source -> {
                if (media == player && completed != null) completed.onCompletion(source);
            });
            try {
                media.setDataSource(getContext(), uri, headers == null || headers.isEmpty() ? null : headers);
                surface = new Surface(texture);
                media.setSurface(surface);
                media.prepareAsync();
            } catch (IOException | RuntimeException failure) {
                // 地址打不开时和系统 VideoView 一样交给 error 监听，由 PlayerActivity 决定重试还是换台。
                release();
                if (error != null) error.onError(media, MediaPlayer.MEDIA_ERROR_UNKNOWN, 0);
            }
        }

        private void release() {
            if (player != null) {
                player.reset();
                player.release();
                player = null;
            }
            if (surface != null) {
                surface.release();
                surface = null;
            }
        }

        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
            open();
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {}

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
            release();
            return true;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

        @Override
        protected void onDetachedFromWindow() {
            release();
            super.onDetachedFromWindow();
        }
    }
}
