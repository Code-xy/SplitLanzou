package com.lanzou.cloud.ui.activity;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.lanzou.cloud.data.Upload;
import com.lanzou.cloud.event.OnUploadListener;
import com.lanzou.cloud.service.UploadService;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;

/**
 * 调试用上传入口：把指定路径的文件直接丢进上传队列，不经过任何 UI 交互。
 * <p>
 * 设计目的：给自动化脚本 / 回归测试使用。方便验证"批量上传、大文件分片上传、
 * 切后台是否会被系统杀掉"这类必须真机跑的场景。
 * <p>
 * <b>刻意不声明 android:exported</b>，所以普通第三方 App 无法调用它；
 * 只有 adb / root shell 才能通过 am start 触发：
 * <pre>
 * am start -n com.lanzou.cloud/.ui.activity.DebugUploadActivity \
 *     -e path /sdcard/Download/test.bin -e folder -1 -e folderName 根目录
 * </pre>
 * <p>
 * <b>主题必须是「可见」主题</b>（这里用 Theme.Translucent.NoTitleBar）。
 * 曾经用 android:style/Theme.NoDisplay，触发框架校验：
 * <pre>
 * // Activity.performResume()
 * // invisible activities must be finished before onResume() completes
 * if (!mVisibleFromClient && !mFinished) {
 *     throw new IllegalStateException("Activity ... did not call finish() prior to onResume() completing");
 * }
 * </pre>
 * NoDisplay 会把 windowNoDisplay 置 1 → mVisibleFromClient=false，而本 Activity 要
 * 异步等 Service 连接、不可能在 onCreate() 里就 finish()，于是每次启动必崩。
 * <p>
 * 落盘结果方便自动化断言：上传结束时把状态写到
 * {@code getExternalFilesDir(null)/debug_upload_result.txt}
 * （设备侧路径 /sdcard/Android/data/com.lanzou.cloud/files/debug_upload_result.txt）。
 *
 * @author Code-xy
 */
public class DebugUploadActivity extends Activity implements ServiceConnection {

    private static final String TAG = "DebugUpload";

    private static final String RESULT_FILE = "debug_upload_result.txt";

    private UploadService uploadService;

    private String path;
    private long folderId;
    private String folderName;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean finishScheduled;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        path = intent.getStringExtra("path");
        String folder = intent.getStringExtra("folder");
        folderId = folder == null ? -1L : Long.parseLong(folder);
        folderName = intent.getStringExtra("folderName");
        if (folderName == null) {
            folderName = "根目录";
        }
        Log.i(TAG, "start path=" + path + ", folderId=" + folderId + ", folderName=" + folderName);
        startService(new Intent(this, UploadService.class));
        bindService(new Intent(this, UploadService.class), this, Context.BIND_AUTO_CREATE);
        // 安全阀：10 秒内没派发成功也要退出，避免调试入口残留窗口
        handler.postDelayed(this::finish, 10000);
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        uploadService = ((UploadService.UploadBinder) service).getService();
        Log.i(TAG, "service connected");
        if (path == null || path.isEmpty()) {
            Log.e(TAG, "path is empty, nothing to upload");
            finish();
            return;
        }
        uploadService.uploadFile(path, folderId, folderName, listener);
        Log.i(TAG, "uploadFile() invoked: " + path);
        // 派发完成即撤离：Service 是 startService 起来的，Activity 退出不影响上传
        if (!finishScheduled) {
            finishScheduled = true;
            handler.postDelayed(this::finish, 1500);
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        uploadService = null;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            unbindService(this);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    /**
     * 上传回调（在工作线程触发），只做日志与落盘，不碰 UI。
     */
    private final OnUploadListener listener = new OnUploadListener() {
        @Override
        public void onUpload(Upload upload) {
            Log.i(TAG, "onUpload state=" + upload.getStatusStr()
                    + " progress=" + upload.getProgress() + "%"
                    + " current=" + upload.getCurrent() + "/" + upload.getLength()
                    + " name=" + upload.getName());
            if (upload.isComplete() || upload.isStop()) {
                writeResult(upload);
            }
        }
    };

    private void writeResult(Upload upload) {
        File file = new File(getExternalFilesDir(null), RESULT_FILE);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file, false))) {
            w.write("name=" + upload.getName() + "\n");
            w.write("path=" + upload.getPath() + "\n");
            w.write("length=" + upload.getLength() + "\n");
            w.write("current=" + upload.getCurrent() + "\n");
            w.write("progress=" + upload.getProgress() + "\n");
            w.write("status=" + upload.getStatusStr() + "\n");
            w.write("fileId=" + upload.getFileId() + "\n");
            w.write("blockSize=" + upload.getBlockSize() + "\n");
        } catch (Throwable e) {
            Log.e(TAG, "writeResult failed: " + e);
        }
        Log.i(TAG, "result written: " + file);
    }
}
