package com.lanzou.cloud.utils;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.pm.PackageInfoCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.lanzou.cloud.LanzouApplication;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * App 更新工具类
 */
public class UpdateUtils {

    private static final String TAG = "UpdateUtils";

    /**
     * 更新检查地址列表。按顺序尝试，任意一个成功就停止。
     * <p>
     * 指向本仓库 master 的 version.json：想发新版只需要
     * 1) 打一个 v* tag（CI 会自动出包并发布 Release）
     * 2) 把 version.json 的 version / versionCode / content 改掉
     * 客户端就会收到更新提示，点"更新"直接跳到本仓库 Release 页。
     */
    private static final String[] UPDATE_URLS = {
            "https://cdn.jsdelivr.net/gh/Code-xy/SplitLanzou@master/version.json",
            "https://raw.githubusercontent.com/Code-xy/SplitLanzou/master/version.json",
    };

    /**
     * 检查更新
     *
     * @param context activity
     */
    public static void checkUpdate(Activity context) {
        OkHttpClient okHttpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build();
        tryNext(context, okHttpClient, 0, null);
    }

    /**
     * 依次尝试每个更新地址
     */
    private static void tryNext(Activity context, OkHttpClient client, int index, String lastError) {
        if (index >= UPDATE_URLS.length) {
            context.runOnUiThread(() -> Toast.makeText(context,
                    "检查更新失败，可前往设置手动获取更新\n" + (lastError == null ? "" : lastError),
                    Toast.LENGTH_LONG).show());
            return;
        }
        Request request = new Request.Builder()
                .url(UPDATE_URLS[index])
                .build();
        okhttp3.Call call = client.newCall(request);
        call.enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull okhttp3.Call c, @NonNull IOException e) {
                tryNext(context, client, index + 1, e.getMessage());
            }

            @Override
            public void onResponse(@NonNull okhttp3.Call c, @NonNull Response response) throws IOException {
                ResponseBody body = response.body();
                if (body == null) {
                    tryNext(context, client, index + 1, "响应为空");
                    return;
                }
                String json = body.string();
                if (!json.trim().startsWith("{")) {
                    tryNext(context, client, index + 1, "响应不是 JSON");
                    return;
                }
                handleUpdate(context, json);
            }
        });
    }

    /**
     * 处理更新
     *
     * @param context activity
     * @param json    返回的 json 内容
     */
    private static void handleUpdate(Activity context, String json) {
        try {
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long currentVersionCode = PackageInfoCompat.getLongVersionCode(packageInfo);

            JSONObject jsonObject = new JSONObject(json);
            int versionCode = jsonObject.getInt("versionCode");
            String versionName = jsonObject.getString("version");
            String content = jsonObject.getString("content");
            String url = jsonObject.getString("url");
            context.runOnUiThread(() -> {
                Log.i(TAG, "更新信息: " + json);
                if (versionCode > currentVersionCode) {
                    Log.i(TAG, "发现新版本: " + versionName);
                    showUpdateDialog(context, versionName, content, url);
                }
            });
        } catch (JSONException | PackageManager.NameNotFoundException e) {
            Log.e(TAG, "处理更新失败: " + e.getMessage());
        }
    }

    /**
     * 显示更新弹窗
     *
     * @param context     activity
     * @param versionName 版本名
     * @param content     更新内容
     * @param url         更新地址
     */
    private static void showUpdateDialog(Activity context, String versionName, String content, String url) {
        // 需要更新了
        new MaterialAlertDialogBuilder(context)
                .setTitle("发现新版本-" + versionName)
                .setMessage(content)
                .setPositiveButton("取消", null)
                .setNeutralButton("Github主页", ((dialog, which) -> {
                    context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LanzouApplication.RELEASES_URL)));
                }))
                .setNegativeButton("更新", (dialog, which) ->
                        context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                ).show();
    }
}
