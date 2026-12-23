package io.mockk.it;

public class PrivateMethodsCls {
    public String call(String value) {
        return describe(value);
    }

    private String describe(int value) {
        return "int";
    }

    private String describe(String value) {
        return "string";
    }
}
