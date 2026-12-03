package com.lanzou.cloud.ui.activity;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import com.lanzou.cloud.service.UploadService;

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
 *
 * @author Code-xy
 */
public class DebugUploadActivity extends Activity implements ServiceConnection {

    private static final String TAG = "DebugUpload";

    private UploadService uploadService;

    private String path;
    private long folderId;
    private String folderName;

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
        uploadService.uploadFile(path, folderId, folderName);
        Log.i(TAG, "uploadFile() invoked: " + path);
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        uploadService = null;
    }
}
