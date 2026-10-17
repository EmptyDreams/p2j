package top.kmar.p2j.abi.values;

import top.kmar.p2j.abi.values.string.PhpString;

public class PhpResource implements IPhpData {

    @Override
    public boolean toBoolean() {
        return false;
    }

    @Override
    public long toLong() {
        return 0;
    }

    @Override
    public double toDouble() {
        return 0.0;
    }

    @Override
    public PhpString toPhpString() {
        throw new UnsupportedOperationException();
    }

    @Override
    public PhpResource copy() {
        return this;
    }

}