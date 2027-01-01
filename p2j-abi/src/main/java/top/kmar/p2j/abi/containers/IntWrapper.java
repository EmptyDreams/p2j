package top.kmar.p2j.abi.containers;

import org.jspecify.annotations.Nullable;

public final class IntWrapper {

    private int value;

    public IntWrapper() {
        this.value = 0;
    }

    public IntWrapper(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public void set(int value) {
        this.value = value;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (o == null || getClass() != o.getClass()) return false;

        IntWrapper that = (IntWrapper) o;
        return value == that.value;
    }

    @Override
    public int hashCode() {
        return value;
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }

}
