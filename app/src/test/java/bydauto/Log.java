package bydauto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Remembers what the fake car was told to do. */
public class Log {
    public static final List<String> calls = new ArrayList<>();

    public static int add(String name, int... values) {
        calls.add(name + Arrays.toString(values));
        return 0;
    }
}
