package net.kdt.pojavlaunch.customcontrols.gamepad;

import android.util.AtomicFile;
import android.util.Log;

import com.movtery.zalithlauncher.feature.version.VersionsManager;
import net.kdt.pojavlaunch.Tools;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Instance-local, detached menu/game bindings. Absence of the file means inherit. */
public final class InstanceGamepadProfile {
    public enum Status { INHERITED, CUSTOM, UNREADABLE }
    static final int LIMIT = 64 * 1024;
    private static final String FILE_NAME = "GamepadProfile-v1.json";
    private GamepadMap menu;
    private GamepadMap game;

    private InstanceGamepadProfile(GamepadMap menu, GamepadMap game) {
        this.menu = copy(menu);
        this.game = copy(game);
    }

    public GamepadMap getMenuMap() { return menu; }
    public GamepadMap getGameMap() { return game; }

    /** Do not copy volatile pressed/toggled runtime state. */
    static GamepadMap copy(GamepadMap map) {
        if (!GamepadMapStore.valid(map)) throw new IllegalArgumentException("Invalid controller map");
        GamepadMap result = GamepadMap.createEmptyMap();
        GamepadEmulatedButton[] src = map.getButtons(), dst = result.getButtons();
        for (int i = 0; i < src.length; i++) {
            dst[i].keycodes = src[i].keycodes.clone();
            if (dst[i] instanceof GamepadButton) {
                ((GamepadButton) dst[i]).isToggleable = ((GamepadButton) src[i]).isToggleable;
            }
        }
        return result;
    }

    public static InstanceGamepadProfile globalSnapshot() {
        GamepadMapStore.load();
        return new InstanceGamepadProfile(GamepadMapStore.getMenuMap(), GamepadMapStore.getGameMap());
    }

    public void reset(boolean inGame) {
        if (inGame) game = GamepadMap.getDefaultGameMap();
        else menu = GamepadMap.getDefaultMenuMap();
    }

    private static File checkedFile(File versionDir, boolean create) throws IOException {
        if (!versionDir.isDirectory() || Files.isSymbolicLink(versionDir.toPath()))
            throw new IOException("Invalid instance directory");
        File dir = VersionsManager.INSTANCE.getZalithVersionPath(versionDir);
        if (!dir.getCanonicalFile().getParentFile().equals(versionDir.getCanonicalFile())
                || Files.isSymbolicLink(dir.toPath()) || (dir.exists() && !dir.isDirectory()))
            throw new IOException("Unsafe profile directory");
        if (create && !dir.isDirectory() && !dir.mkdir()) throw new IOException("Cannot create profile directory");
        File file = new File(dir, FILE_NAME);
        for (File check : new File[]{file, new File(dir, FILE_NAME + ".new"), new File(dir, FILE_NAME + ".bak")}) {
            if (Files.isSymbolicLink(check.toPath()) || (check.exists() && !check.isFile()))
                throw new IOException("Unsafe profile file");
        }
        return file;
    }

    private static boolean exists(File file) {
        return file.exists() || new File(file.getPath() + ".bak").exists();
    }

    private static InstanceGamepadProfile read(File file) throws IOException {
        try (FileInputStream in = new AtomicFile(file).openRead()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > LIMIT) throw new IOException("Controller profile too large");
                out.write(buf, 0, n);
            }
            return decode(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    public static Status status(File versionDir) {
        try {
            File file = checkedFile(versionDir, false);
            if (!exists(file)) return Status.INHERITED;
            read(file);
            return Status.CUSTOM;
        } catch (IOException | RuntimeException ex) {
            return Status.UNREADABLE;
        }
    }

    /** Load explicit override, or fall back to a detached copy of the current global maps. */
    public static InstanceGamepadProfile edit(File versionDir) {
        try {
            File file = checkedFile(versionDir, false);
            if (exists(file)) return read(file);
        } catch (IOException | RuntimeException ex) {
            Log.w("InstanceGamepadProfile", "Cannot read instance profile; using global bindings", ex);
        }
        return globalSnapshot();
    }

    public String encode() {
        return Tools.GLOBAL_GSON.toJson(new InstanceGamepadProfile(menu, game));
    }

    public static InstanceGamepadProfile decode(String json) {
        if (json == null || json.length() > LIMIT) throw new IllegalArgumentException("Invalid profile size");
        InstanceGamepadProfile raw = Tools.GLOBAL_GSON.fromJson(json, InstanceGamepadProfile.class);
        if (raw == null) throw new IllegalArgumentException("Empty controller profile");
        return new InstanceGamepadProfile(raw.menu, raw.game);
    }

    public void save(File versionDir) throws IOException {
        byte[] bytes = encode().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT) throw new IOException("Controller profile too large");
        AtomicFile file = new AtomicFile(checkedFile(versionDir, true));
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(bytes);
            file.finishWrite(stream);
        } catch (IOException | RuntimeException e) {
            if (stream != null) file.failWrite(stream);
            throw e;
        }
    }

    /** Explicitly remove only this instance's profile. Never mutate global bindings. */
    public static void inherit(File versionDir) throws IOException {
        File base = checkedFile(versionDir, false);
        new AtomicFile(base).delete();
        if (exists(base) || new File(base.getPath() + ".new").exists())
            throw new IOException("Cannot remove instance controller profile");
    }
}
