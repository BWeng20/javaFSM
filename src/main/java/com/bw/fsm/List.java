package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.function.Predicate;

/**
 * Wrapper around a java.util.List, only here to simulate the "List" of the W3C Algorithm -
 * including some extensions needed.
 */
public class List<E> {

    public final java.util.List<E> data;

    public List() {
        this.data = new ArrayList<>();
    }


    public List(@NotNull java.util.List<E> data) {
        this.data = data;
    }

    /**
     * Extension to create a list from an array.
     */
    public static <E> @NotNull List<E> from_array(E @NotNull [] l) {
        return new List<>(new ArrayList<>(Arrays.asList(l)));
    }

    /**
     * Extension to return the current size of the list.
     */
    public int size() {
        return data.size();
    }

    /**
     * Extension to add an element at the end of the list.
     */
    public void push(@NotNull E e) {
        data.add(e);
    }

    /**
     * Extension to merge the specified list into this list.
     */
    public void push_set(@NotNull OrderedSet<E> l) {
        this.data.addAll(l.data);
    }

    /**
     * <b>W3C says:</b> Returns the head of the list
     */
    public @Nullable E head() {
        return this.data.isEmpty() ? null : this.data.getFirst();
    }

    /**
     * <b>W3C says:</b>
     * Returns the tail of the list (i.e., the rest of the list once the head is removed)
     */
    public @NotNull List<E> tail() {
        List<E> t = new List<>(new ArrayList<>(this.data));
        t.data.removeFirst();
        return t;
    }

    /**
     * W3C says*:
     * Returns the list appended with l
     */
    public @NotNull List<E> append(@NotNull List<E> l) {
        List<E> t = new List<>(new ArrayList<>(this.data.size() + l.data.size()));
        t.data.addAll(this.data);
        t.data.addAll(l.data);
        return t;
    }

    /**
     * <b>W3C says:</b><br>
     * Returns the list appended with l
     */
    public @NotNull List<E> append_set(@NotNull OrderedSet<E> l) {
        List<E> t = new List<>(new ArrayList<>(this.data.size() + l.data.size()));
        t.data.addAll(this.data);
        t.data.addAll(l.data);
        return t;
    }

    /**
     * <b>W3C says:</b><br>
     * Returns the list of elements that satisfy the predicate f
     * # Actual Implementation:
     * Can't name the function "filter" because this get in conflict with pre-defined "filter"
     * that is introduced by the Iterator-implementation.
     */
    public @NotNull List<E> filter_by(@NotNull Predicate<E> f) {
        List<E> t = new List<>(new ArrayList<>(data.size()));
        for (E e : this.data) {
            if (f.test(e)) {
                t.data.add(e);
            }
        }
        return t;
    }

    /**
     * <b>W3C says:</b><br>
     * Returns true if some element in the list satisfies the predicate f.  Returns false for an empty list.
     */
    public boolean some(@NotNull Predicate<E> f) {
        for (E e : this.data) {
            if (f.test(e)) {
                return true;
            }
        }
        return false;
    }

    /**
     * <b>W3C says:</b><br>
     * Returns true if every element in the list satisfies the predicate f.  Returns true for an empty list.
     */
    public boolean every(@NotNull Predicate<E> f) {
        for (E e : this.data) {
            if (!f.test(e)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns a sorted copy of the list .
     */

    public @NotNull List<E> sort(@NotNull Comparator<E> compare) {
        List<E> t = new List<>(new ArrayList<>(data));
        t.data.sort(compare);
        return t;
    }

    /**
     * Extension to support "for in"semantics .
     */

    public @NotNull Iterator<E> iterator() {
        return data.iterator();
    }

    /**
     * Extension to support conversion to ordered sets.<p>
     * Returns a new OrderedSet with
     * copies of the elements in this list .
     * <p>
     * Duplicates are removed.
     */
    public @NotNull OrderedSet<E> to_set() {
        OrderedSet<E> s = new OrderedSet<>(data.size());
        for (E e : data) {
            s.add(e);
        }
        return s;
    }

    /**
     * Returns the last element
     * as mutable reference .
     */
    public @Nullable E last() {
        return data.isEmpty() ? null : data.getLast();
    }

    @Override
    public String toString() {
        return data.toString();
    }
}
