package top.kmar.p2j.abi.values;

import org.jspecify.annotations.Nullable;
import top.kmar.p2j.abi.PhpClass;

import java.util.Map;

public abstract class PhpObject implements IPhpData {

    private @Nullable Map<String, Object> dynamicProperties;

    public @Nullable Object getProperty(PhpClass scope, String name) {
        return dynamicProperties == null ? null : dynamicProperties.get(name);
    }

    public int compare(PhpObject other) {
        return 0;
    }

    @Override
    public boolean toBoolean() {
        throw new UnsupportedOperationException("PHP object boolean conversion is not implemented");
    }

    @Override
    public long toLong() {
        throw new UnsupportedOperationException("PHP object integer conversion is not implemented");
    }

    @Override
    public double toDouble() {
        throw new UnsupportedOperationException("PHP object float conversion is not implemented");
    }

    @Override
    public PhpObject copy() {
        return this;
    }

}
