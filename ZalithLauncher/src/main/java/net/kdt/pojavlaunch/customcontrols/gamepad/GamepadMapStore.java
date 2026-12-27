package net.kdt.pojavlaunch.customcontrols.gamepad;

import android.util.Log;
import android.util.AtomicFile;

import com.google.gson.JsonParseException;
import com.movtery.zalithlauncher.utils.path.PathManager;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class GamepadMapStore {
    private static File storeFile() { return new File(PathManager.DIR_DATA, "gamepad_map.json"); }
    private static GamepadMapStore sMapStore;
    private GamepadMap mInMenuMap;
    private GamepadMap mInGameMap;
    private static GamepadMapStore createDefault() {
        GamepadMapStore mapStore = new GamepadMapStore();
        mapStore.mInGameMap = GamepadMap.getDefaultGameMap();
        mapStore.mInMenuMap = GamepadMap.getDefaultMenuMap();
        return mapStore;
    }

    private static void loadIfNecessary() {
        if(sMapStore == null) load();
    }

    static boolean valid(GamepadMap map) {
        if (map == null) return false;
        for (GamepadEmulatedButton button : map.getButtons()) {
            if (button == null || button.keycodes == null || button.keycodes.length != 4) return false;
            for (short key : button.keycodes) if (key < GamepadMap.UNSPECIFIED || key > 348) return false;
        }
        return true;
    }

    public static synchronized void load() {
        File STORE_FILE = storeFile();
        GamepadMapStore mapStore = null;
        if(STORE_FILE.exists() && STORE_FILE.canRead()) {
            try {
                String storeFileContent = new String(new AtomicFile(STORE_FILE).readFully(), StandardCharsets.UTF_8);
                mapStore = Tools.GLOBAL_GSON.fromJson(storeFileContent, GamepadMapStore.class);
            } catch (JsonParseException | IOException e) {
                Log.w("GamepadMapStore", "Map store failed to load!", e);
            }
        }
        if(mapStore == null) mapStore = createDefault();
        if (!valid(mapStore.mInGameMap)) mapStore.mInGameMap = GamepadMap.getDefaultGameMap();
        if (!valid(mapStore.mInMenuMap)) mapStore.mInMenuMap = GamepadMap.getDefaultMenuMap();
        sMapStore = mapStore;
    }

    public static synchronized void save() throws IOException {
        loadIfNecessary();
        File file = storeFile();
        FileUtils.ensureParentDirectory(file);
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream stream = null;
        try {
            stream = atomic.startWrite();
            stream.write(Tools.GLOBAL_GSON.toJson(sMapStore).getBytes(StandardCharsets.UTF_8));
            atomic.finishWrite(stream);
        } catch (IOException | RuntimeException e) {
            if (stream != null) atomic.failWrite(stream);
            throw e;
        }
    }

    /** The mapper resets only the currently selected menu/game profile, on explicit confirmation. */
    public static synchronized void resetDefaults(boolean game) throws IOException {
        loadIfNecessary();
        GamepadMap previous = game ? sMapStore.mInGameMap : sMapStore.mInMenuMap;
        if (game) sMapStore.mInGameMap = GamepadMap.getDefaultGameMap();
        else sMapStore.mInMenuMap = GamepadMap.getDefaultMenuMap();
        try { save(); }
        catch(IOException | RuntimeException e) {
            if (game) sMapStore.mInGameMap = previous;
            else sMapStore.mInMenuMap = previous;
            throw e;
        }
    }

    public static synchronized GamepadMap getGameMap() {
        loadIfNecessary();
        return sMapStore.mInGameMap;
    }

    public static synchronized GamepadMap getMenuMap() {
        loadIfNecessary();
        return sMapStore.mInMenuMap;
    }
}
