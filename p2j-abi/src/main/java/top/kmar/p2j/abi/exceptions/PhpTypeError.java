package top.kmar.p2j.abi.exceptions;

/** PHP 的 TypeError。 */
public final class PhpTypeError extends PhpError {

    public PhpTypeError(String message) {
        super(message);
    }

}