package top.kmar.p2j.abi.exceptions;

public class P2jInternalException extends IllegalStateException {

    public P2jInternalException(String message) {
        super(message);
    }

    public P2jInternalException(String message, Throwable cause) {
        super(message, cause);
    }

}