package it.biblioteca.test;

import java.util.Collection;
import java.util.Iterator;

/**
 * Corpi JSON per i test, scritti a mano per poter produrre anche quelli non validi. {@code oggetto("nome", "Mario", "anno",
 * 1990)} diventa {@code {"nome":"Mario","anno":1990}}: testi tra virgolette (con gli apici protetti), numeri e booleani
 * cosi' come sono, {@code null} come {@code null}, collezioni come array. Una coppia con valore {@link #ASSENTE} si salta,
 * per provare un campo mancante.
 */
public final class Json {

    /** Segnaposto: il campo non compare nel corpo. */
    public static final Object ASSENTE = new Object();

    private Json() {
    }

    public static String oggetto(Object... coppie) {
        StringBuilder b = new StringBuilder("{");
        boolean primo = true;
        for (int i = 0; i < coppie.length; i += 2) {
            if (coppie[i + 1] == ASSENTE) {
                continue;
            }
            if (!primo) {
                b.append(',');
            }
            primo = false;
            b.append(valore(coppie[i])).append(':').append(valore(coppie[i + 1]));
        }
        return b.append('}').toString();
    }

    /** Il corpo {@code base} (campi in ordine di inserimento) con un campo sostituito o, con {@link #ASSENTE}, tolto. */
    public static String con(java.util.Map<String, Object> base, String campo, Object nuovo) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>(base);
        m.put(campo, nuovo);
        java.util.List<Object> coppie = new java.util.ArrayList<>();
        m.forEach((k, v) -> {
            coppie.add(k);
            coppie.add(v);
        });
        return oggetto(coppie.toArray());
    }

    public static String valore(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Number || v instanceof Boolean) {
            return v.toString();
        }
        if (v instanceof java.util.Map<?, ?> m) {
            Object[] coppie = new Object[m.size() * 2];
            int i = 0;
            for (java.util.Map.Entry<?, ?> e : m.entrySet()) {
                coppie[i++] = e.getKey();
                coppie[i++] = e.getValue();
            }
            return oggetto(coppie);
        }
        if (v instanceof Collection<?> c) {
            StringBuilder b = new StringBuilder("[");
            for (Iterator<?> it = c.iterator(); it.hasNext();) {
                b.append(valore(it.next()));
                if (it.hasNext()) {
                    b.append(',');
                }
            }
            return b.append(']').toString();
        }
        return "\"" + v.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
