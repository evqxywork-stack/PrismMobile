package net.kdt.pojavlaunch.tasks;

import static net.kdt.pojavlaunch.utils.DownloadUtils.downloadString;

import android.util.AtomicFile;
import androidx.annotation.Nullable;

import com.movtery.zalithlauncher.feature.log.Logging;
import com.movtery.zalithlauncher.task.Task;
import com.movtery.zalithlauncher.utils.path.PathManager;
import com.movtery.zalithlauncher.utils.ZHTools;
import com.movtery.zalithlauncher.utils.path.UrlManager;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Keep the complete official manifest, including snapshots and legacy releases. */
public class AsyncVersionList {
    private static final Object CACHE_LOCK = new Object();
    private static final long CACHE_MS = 60 * 60 * 1000L;

    /** Refresh button forces a network check; background startup can use a recent cache. */
    public void getVersionList(@Nullable VersionDoneListener listener, boolean forceRefresh) {
        Task.runTask(() -> {
            JMinecraftVersionList result;
            synchronized (CACHE_LOCK) {
                File file = new File(PathManager.FILE_VERSION_LIST);
                AtomicFile cache = new AtomicFile(file);
                JMinecraftVersionList cached = readCache(cache);
                result = cached;
                if (forceRefresh || cached == null ||
                        ZHTools.getCurrentTimeMillis() > file.lastModified() + CACHE_MS) {
                    try {
                        String json = downloadString(UrlManager.URL_MINECRAFT_VERSION_REPOS);
                        JMinecraftVersionList refreshed = parseManifest(json);
                        writeCache(cache, json);
                        result = refreshed;
                        Logging.i("AsyncVersionList", "Updated official list, versions=" + result.versions.length);
                    } catch (Exception e) {
                        // Do not discard the known-good list if the download is interrupted or invalid.
                        Logging.e("AsyncVersionList", "Manifest refresh failed; retaining cached versions", e);
                    }
                }
            }
            if (listener != null) listener.onVersionDone(result);
            return null;
        }).execute();
    }

    /** Reject a corrupt response before replacing cached metadata. */
    public static JMinecraftVersionList parseManifest(String json) throws IOException {
        JMinecraftVersionList list = Tools.GLOBAL_GSON.fromJson(json, JMinecraftVersionList.class);
        if (list == null || list.latest == null || list.versions == null || list.versions.length == 0)
            throw new IOException("Incomplete official Minecraft version manifest");
        for (JMinecraftVersionList.Version version : list.versions) {
            if (version == null || version.id == null || version.url == null || version.type == null)
                throw new IOException("Invalid entry in Minecraft version manifest");
        }
        return list;
    }

    @Nullable
    private static JMinecraftVersionList readCache(AtomicFile cache) {
        try {
            return parseManifest(new String(cache.readFully(), StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeCache(AtomicFile cache, String json) throws IOException {
        FileOutputStream stream = cache.startWrite();
        try {
            stream.write(json.getBytes(StandardCharsets.UTF_8));
            cache.finishWrite(stream);
        } catch (IOException e) {
            cache.failWrite(stream);
            throw e;
        }
    }

    public interface VersionDoneListener { void onVersionDone(JMinecraftVersionList versions); }
}
