package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;

/// *W3C says*:
/// table\[foo] returns the value associated with foo.
/// table\[foo] = bar sets the value associated with foo to be bar.
/// ### Actual implementation:
/// Instead of the Operators, methods are used.
public class HashTable<K, T> {
    public HashMap<K, T> data;

    public HashTable() {
        data = new HashMap<>();
    }

    /// Extension to re-use exiting instances.
    public void clear() {
        this.data.clear();
    }

    public void put(@NotNull K k, @Nullable T v) {
        this.data.put(k, v);
    }

    public void put_all(@NotNull HashTable<K, T> t) {
        this.data.putAll(t.data);
    }

    public boolean has(@NotNull K k) {
        return this.data.containsKey(k);
    }

    public @Nullable T get(@NotNull K k) {
        return this.data.get(k);
    }
}
