// SPDX-License-Identifier: GPL-3.0-or-later
package com.rs.jagex;

import com.rs.SinglePlayerLauncher;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Arrays;

/** Cache-free preference checks and an optional isolated native-failure test driver. */
public final class GraphicsChecks {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--runtime")) {
            SinglePlayerLauncher.main(new String[0]);
            LibraryLoader original = null;
            BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
            String command;
            while ((command = input.readLine()) != null) {
                switch (command) {
                    case "block-native" -> {
                        original = LibraryLoader.getLoader();
                        LibraryLoader delegate = original;
                        Class404.LIBRARY_LOADER = new LibraryLoader() {
                            public boolean containsLibrary(String name) { return delegate.containsLibrary(name); }
                            public boolean hasDxLibrary() { return delegate.hasDxLibrary(); }
                            public boolean loadLibrary(String name) { return false; }
                            public boolean unload() { return delegate.unload(); }
                        };
                        System.out.println("TEST: native renderer initialization will be denied");
                    }
                    case "restore-native" -> {
                        check(original != null, "Native loader was not replaced");
                        Class404.LIBRARY_LOADER = original;
                    }
                    case "state" -> System.out.println("TEST renderer=" + Renderers.CURRENT_RENDERER.getClass().getSimpleName()
                            + " active=" + Class393.preferences.currentToolkit.getValue()
                            + " saved=" + Class393.preferences.toolKit.getValue()
                            + " safe=" + Class393.preferences.safeMode.getValue());
                    case "exit" -> System.exit(0);
                    default -> throw new IllegalArgumentException("Unknown test command");
                }
            }
            return;
        }
        check(args.length == 1 && args[0].equals("--preferences"), "Choose --preferences or --runtime");
        Engine.MAX_MEMORY = 2048;
        Engine.AVAILABLE_PROCESSORS = 4;
        Class402.aString4828 = "amd64";
        Class404.LIBRARY_LOADER = new LibraryLoader() {
            public boolean containsLibrary(String name) { return false; }
            public boolean hasDxLibrary() { return false; }
            public boolean loadLibrary(String name) { throw new AssertionError("Preference test requested a native library"); }
            public boolean unload() { return true; }
        };
        GamePreferences preferences = new GamePreferences(Game.darkan);
        check(preferences.toolKit.getValue() == 5, "Default HD toolkit changed");
        check(preferences.safeMode.getValue() == 0, "Fresh preferences unexpectedly require safe mode");
        preferences.setValue(preferences.toolKit, 5);
        preferences.setValue(preferences.safeMode, 1);
        preferences.setValue(preferences.brightness, 2);
        preferences.setValue(preferences.customCursors, 0);
        ByteBuf encoded = preferences.encode();
        GamePreferences restored = new GamePreferences(new ByteBuf(Arrays.copyOf(encoded.buffer, encoded.index)), Game.darkan);
        check(restored.toolKit.getValue() == 5, "HD choice lost in preference round trip");
        check(restored.safeMode.getValue() == 1, "Crash recovery marker lost in preference round trip");
        check(restored.brightness.method12865() == 2, "Brightness lost in preference round trip");
        check(restored.customCursors.method12675() == 0, "Cursor setting lost in preference round trip");
        byte[] legacy = new byte[encoded.index - 1];
        System.arraycopy(encoded.buffer, 0, legacy, 0, 24);
        System.arraycopy(encoded.buffer, 25, legacy, 24, encoded.index - 25);
        GamePreferences older = new GamePreferences(new ByteBuf(legacy), Game.darkan);
        check(older.safeMode.getValue() == 1 && older.toolKit.getValue() == 5,
                "Version-27 layout without the cursor byte lost recovery settings");
        restored.setValue(restored.safeMode, 0);
        encoded = restored.encode();
        GamePreferences clean = new GamePreferences(new ByteBuf(Arrays.copyOf(encoded.buffer, encoded.index)), Game.darkan);
        check(clean.safeMode.getValue() == 0 && clean.toolKit.getValue() == 5, "Clean startup reset HD choice");
        System.out.println("PASS: HD defaults, graphics preference round trip and crash-marker persistence without native libraries");
    }
}
