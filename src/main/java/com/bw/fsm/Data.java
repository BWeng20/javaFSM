package com.bw.fsm;

import com.bw.fsm.datamodel.SourceCode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import java.util.List;

/**
 * Data Variant used to handle data in a type-safe but Datamodel-agnostic way.
 */
@SuppressWarnings("unused")
public abstract class Data {

    public final DataType type;

    private boolean read_only = false;

    public final static int DATA_FLAG_READONLY = 1;

    /**
     * Tries to convert the data to a number.
     *
     * @return default returns 0.
     */
    public @NotNull Number as_number() {
        return NUL;
    }

    /**
     * Get a simple representation.
     */

    public boolean is_numeric() {
        return false;
    }

    public abstract boolean is_empty();

    /**
     * The largest integer that can be represented safely by a double.
     */
    public static final long MAX_SAFE_INTEGER = (1L << 53) - 1;

    private static final java.lang.Integer NUL = 0;
    private static final java.lang.Integer ONE = 1;

    protected Data(@NotNull DataType type) {
        this.type = type;
    }

    public boolean is_readonly() {
        return read_only;
    }

    /**
     * Marks the data with all elements as read-only or writable.
     * Shared constants (null, none and booleans) are not affected.
     */
    public void set_readonly(boolean read_only) {
        this.read_only = read_only;
    }

    /**
     * Converts numbers without a fraction to an integer.
     *
     * @return the integer or null if the data is something else.
     */
    public static @Nullable Long numeric_to_integer(@NotNull Data data) {
        if (data instanceof Data.Integer integer)
            return integer.value;
        if (data instanceof Data.Double number
                && Math.abs(number.value % 1) < 0.001
                && number.value >= Long.MIN_VALUE && number.value <= Long.MAX_VALUE)
            return (long) number.value;
        return null;
    }

    /**
     * Converts the data to a text for users and keys, in contrast to "toString" without any brackets.
     */
    public @NotNull java.lang.String to_text() {
        return toString();
    }

    /**
     * Tries to convert some object to a Data instance.
     *
     * @param value The value,
     * @return The data wrapper. If the type could not be handled explixitly,
     * a Data.String is returned with the result of <code>value.toString()</code>.
     */
    public static @NotNull Data fromObject(@Nullable Object value) {
        if (value == null)
            return Null.NULL;
        if (value instanceof java.lang.String)
            return new Data.String((java.lang.String) value);
        if (value instanceof Number nb) {
            if (nb instanceof Long || nb instanceof java.lang.Integer || nb instanceof Short || nb instanceof Byte)
                return new Data.Integer(nb.longValue());
            double v = nb.doubleValue();
            if (((long) v) == v && Math.abs(v) <= MAX_SAFE_INTEGER)
                return new Data.Integer((long) v);
            else
                return new Data.Double(v);
        }
        if (value instanceof java.lang.Boolean b) {
            return Boolean.fromBoolean(b);
        }
        if (value instanceof Collection<?> c) {
            List<Data> l = new ArrayList<>(c.size());
            for (Object o : c) {
                l.add(fromObject(o));
            }
            return new Data.Array(l);
        }
        if (value instanceof java.util.Map<?, ?> m) {
            java.util.Map<java.lang.String, Data> md = new HashMap<>(m.size());
            for (var entry : m.entrySet()) {
                md.put(entry.getKey().toString(), fromObject(entry.getValue()));
            }
            return new Data.Map(md);
        }
        Log.warn("Conversion from '%s' to Data with unknown %s", value, value.getClass());
        return new Data.String(value.toString());
    }

    private static @NotNull Number parseNumber(@NotNull java.lang.String s) {
        try {
            return java.lang.Double.valueOf(s);
        } catch (NumberFormatException e) {
            return NUL;
        }
    }

    /**
     * Gets a deep copy
     *
     * @return deep copy of the data element.
     */
    public abstract @NotNull Data getCopy();

    public static final class Integer extends Data {
        public final long value;

        public Integer(long value) {
            super(DataType.Integer);
            this.value = value;
        }

        @Override
        public @NotNull Number as_number() {
            return value;
        }

        @Override
        public boolean is_numeric() {
            return true;
        }

        @Override
        public boolean is_empty() {
            return false;
        }

        @Override
        public java.lang.String toString() {
            return Long.toString(value);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Integer i) {
                return value == i.value;
            }
            if (o instanceof Double i) {
                return value == i.value;
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new Integer(this.value);
        }
    }

    public static final class Double extends Data {
        public final double value;

        public Double(double value) {
            super(DataType.Double);
            this.value = value;
        }

        @Override
        public @NotNull Number as_number() {
            return value;
        }

        @Override
        public boolean is_numeric() {
            return true;
        }

        @Override
        public boolean is_empty() {
            return false;
        }

        @Override
        public java.lang.String toString() {
            return toString(value);
        }

        /**
         * Whole numbers have no fraction and exponents are never used.
         */
        public static @NotNull java.lang.String toString(double value) {
            if (java.lang.Double.isNaN(value))
                return "NaN";
            if (java.lang.Double.isInfinite(value))
                return value > 0 ? "inf" : "-inf";
            if (value == 0)
                return 1 / value < 0 ? "-0" : "0";
            return new BigDecimal(java.lang.Double.toString(value)).stripTrailingZeros().toPlainString();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Double i) {
                return value == i.value;
            }
            if (o instanceof Integer i) {
                return value == i.value;
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new Double(this.value);
        }
    }

    public static final class String extends Data {
        final public @NotNull java.lang.String value;

        public String(@NotNull java.lang.String value) {
            super(DataType.String);
            this.value = value;
        }

        @Override
        public @NotNull Number as_number() {
            return parseNumber(value);
        }

        @Override
        public boolean is_empty() {
            return value.isEmpty();
        }

        @Override
        public @NotNull java.lang.String toString() {
            return value;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof String i) {
                return Objects.equals(value, i.value);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new String(this.value);
        }
    }

    public static final class Boolean extends Data {
        public final boolean value;

        public final static Boolean TRUE = new Boolean(true);
        public final static Boolean FALSE = new Boolean(false);

        private Boolean(boolean value) {
            super(DataType.Boolean);
            this.value = value;
        }

        public static @NotNull Boolean fromBoolean(boolean v) {
            return v ? TRUE : FALSE;
        }

        @Override
        public @NotNull Number as_number() {
            return value ? ONE : NUL;
        }

        @Override
        public void set_readonly(boolean read_only) {
            // Shared constants
        }

        @Override
        public boolean is_empty() {
            return false;
        }

        @Override
        public java.lang.String toString() {
            return java.lang.Boolean.toString(value);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Boolean i) {
                return value == i.value;
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            // Immutable, no need to copy.
            return this;
        }
    }

    public static final class Array extends Data {

        public List<Data> values;

        public Array(@NotNull List<Data> values) {
            super(DataType.Array);
            this.values = values;
        }

        @Override
        public boolean is_empty() {
            return values.isEmpty();
        }

        public @NotNull Number as_number() {
            return values.size();
        }

        @Override
        public java.lang.String toString() {
            return values.stream().map(Data::toString).collect(Collectors.joining(",", "[", "]"));
        }

        @Override
        public @NotNull java.lang.String to_text() {
            return values.stream().map(Data::to_text).collect(Collectors.joining(","));
        }

        @Override
        public void set_readonly(boolean read_only) {
            super.set_readonly(read_only);
            values.forEach(value -> value.set_readonly(read_only));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Array i) {
                return values.equals(i.values);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            Array a = new Array(new ArrayList<>(this.values.size()));
            for (Data d : values) {
                a.values.add(d.getCopy());
            }
            return a;
        }
    }

    /**
     * A map, can also be used to store "object"-like data-structures.
     */
    public static final class Map extends Data {

        public java.util.Map<java.lang.String, Data> values;

        public Map(@NotNull java.util.Map<java.lang.String, Data> values) {
            super(DataType.Map);
            this.values = values;
        }

        @Override
        public boolean is_empty() {
            return values.isEmpty();
        }

        @Override
        public @NotNull Number as_number() {
            return values.size();
        }

        @Override
        public java.lang.String toString() {
            return values.entrySet().stream().map(entry -> "'" + entry.getKey() + "':" + entry.getValue())
                    .collect(Collectors.joining(",", "{", "}"));
        }

        @Override
        public @NotNull java.lang.String to_text() {
            return values.entrySet().stream().map(entry -> entry.getKey() + ":" + entry.getValue().to_text())
                    .collect(Collectors.joining(","));
        }

        @Override
        public void set_readonly(boolean read_only) {
            super.set_readonly(read_only);
            values.values().forEach(value -> value.set_readonly(read_only));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Map i) {
                return values.equals(i.values);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            HashMap<java.lang.String, Data> a = new HashMap<>();
            for (var d : values.entrySet()) {
                a.put(d.getKey(), d.getValue().getCopy());
            }
            return new Map(a);
        }
    }

    public static final class Null extends Data {

        private Null() {
            super(DataType.Null);
        }

        @Override
        public java.lang.String toString() {
            return "null";
        }

        @Override
        public boolean is_empty() {
            return true;
        }

        public static final Data NULL = new Null();

        @Override
        public void set_readonly(boolean read_only) {
            // Shared constant
        }

        @Override
        public @NotNull Data getCopy() {
            return NULL;
        }

        @Override
        @SuppressWarnings("EqualsWhichDoesntCheckParameterClass")
        public boolean equals(Object o) {
            return o == NULL;
        }
    }

    /**
     * Special placeholder to indicate an error
     */
    public static class Error extends Data {
        java.lang.String message;

        public Error(@Nullable java.lang.String message) {
            super(DataType.Error);
            this.message = message;
        }

        @Override
        public java.lang.String toString() {
            return message;
        }

        @Override
        public boolean is_empty() {
            return true;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Error err) {
                return Objects.equals(this.message, err.message);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new Error(message);
        }

    }

    /**
     * Special placeholder to indicate a fsm definition indie &lt;content> elements.
     */
    public static final class FsmDefinition extends Data {
        public Fsm fsm;
        public java.lang.String xml;

        public FsmDefinition(@NotNull java.lang.String xml, @NotNull Fsm fsm) {
            super(DataType.Fsm);
            this.fsm = fsm;
            this.xml = xml;
        }

        @Override
        public boolean is_empty() {
            return fsm == null;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof FsmDefinition s) {
                // No feasible way to compare FSM by content.
                return fsm == s.fsm || Objects.equals(this.xml, s.xml);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new FsmDefinition(xml, fsm);
        }

        @Override
        public java.lang.String toString() {
            return "SM {" + xml + "}";
        }

    }

    /**
     * Special placeholder to indicate script source (from FSM definition)
     * that needs to be evaluated by the datamodel.
     */
    public static final class Source extends Data {

        public SourceCode source;

        public Source(@NotNull SourceCode source) {
            super(DataType.Source);
            this.source = source;
        }

        @Override
        public @NotNull Number as_number() {
            return source == null ? NUL : parseNumber(source.source);
        }

        /**
         * Create a Data.Source from a String with invalid id.
         * Should be used for calculated script source, that is not part of FSM definition.
         */
        public Source(@NotNull java.lang.String source) {
            super(DataType.Source);
            this.source = new SourceCode(source, 0);
        }

        public Source(@NotNull String source) {
            super(DataType.Source);
            this.source = new SourceCode(source.value, 0);
        }

        @Override
        public boolean is_empty() {
            return source == null || source.is_empty();
        }

        @Override
        public java.lang.String toString() {
            return source == null ? "null" : source.source;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o instanceof Source s) {
                return Objects.equals(this.source, s.source);
            }
            return false;
        }

        @Override
        public @NotNull Data getCopy() {
            return new Source(source);
        }
    }

    /**
     * Special placeholder to indicate empty content.
     * There is only one instance.
     */
    public static final class None extends Data {

        private None() {
            super(DataType.None);
        }

        @Override
        public java.lang.String toString() {
            return "";
        }

        @Override
        public boolean is_empty() {
            return true;
        }

        public static final Data NONE = new None();

        @Override
        public void set_readonly(boolean read_only) {
            // Shared constant
        }

        @Override
        public @NotNull java.lang.String to_text() {
            return "none";
        }

        @Override
        public @NotNull Data getCopy() {
            return NONE;
        }

        @Override
        @SuppressWarnings("EqualsWhichDoesntCheckParameterClass")
        public boolean equals(Object o) {
            return o == NONE;
        }

    }

}
