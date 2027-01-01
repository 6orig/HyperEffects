package de.robv.android.xposed;

import java.io.File;
import java.util.Set;

public final class XSharedPreferences {
    public XSharedPreferences(String packageName, String prefFileName) {}

    public File getFile() { throw new UnsupportedOperationException("stub"); }

    public void reload() { throw new UnsupportedOperationException("stub"); }

    public boolean hasFileChanged() { throw new UnsupportedOperationException("stub"); }

    public boolean contains(String key) { throw new UnsupportedOperationException("stub"); }

    public boolean getBoolean(String key, boolean def) { throw new UnsupportedOperationException("stub"); }

    public String getString(String key, String def) { throw new UnsupportedOperationException("stub"); }

    public Set<String> getStringSet(String key, Set<String> def) { throw new UnsupportedOperationException("stub"); }
}
