package com.tbs.web.exception;

/**
 * 令牌已过期异常
 *
 * @author tbs
 */
public class InvalidTokenException extends ReLoginRequestException {

    public InvalidTokenException(String msg) {
        super(msg);
    }

    public InvalidTokenException(String msg, Throwable cause) {
        super(msg, cause);
    }

}
