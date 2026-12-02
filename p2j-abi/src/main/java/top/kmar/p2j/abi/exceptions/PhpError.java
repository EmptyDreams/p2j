package top.kmar.p2j.abi.exceptions;

public abstract class PhpError extends RuntimeException {

    public PhpError(String message) {
        super(message);
    }

}