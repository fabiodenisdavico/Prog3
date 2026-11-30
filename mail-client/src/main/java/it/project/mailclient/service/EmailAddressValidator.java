package it.project.mailclient.service;

import java.util.*;
import java.util.regex.Pattern;

public final class EmailAddressValidator {
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@"
                    + "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+");
    private EmailAddressValidator() {}
    public static String validate(String value) {
        String address = value == null ? "" : value.trim();
        if (address.length() > 254 || !EMAIL.matcher(address).matches())
            throw new IllegalArgumentException("Indirizzo non valido: " + address);
        return address;
    }
    public static List<String> recipients(String text) {
        if (text == null || text.isBlank())
            throw new IllegalArgumentException("Inserisci almeno un destinatario.");
        Set<String> result = new LinkedHashSet<>();
        for (String item : text.split("[,;]", -1)) result.add(validate(item));
        return List.copyOf(result);
    }
}
