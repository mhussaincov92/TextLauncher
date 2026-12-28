package ademar.textlauncher;

import java.util.Locale;

final class Model {

    final long id;
    final String label;
    final String labelSearch;
    final String packageName;

    Model(long id, String label, String packageName) {
        this.id = id;
        this.label = label;
        this.labelSearch = label.toLowerCase(Locale.ROOT);
        this.packageName = packageName;
    }

}
