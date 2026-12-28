package ademar.textlauncher;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small text-only app list with a precomputed filtered view for cheap row access. */
public final class Adapter extends BaseAdapter {
    private final ArrayList<Model> allModels = new ArrayList<>();
    private final ArrayList<Model> visibleModels = new ArrayList<>();

    @Override
    public int getCount() {
        return visibleModels.size();
    }

    @Override
    public Model getItem(int index) {
        return visibleModels.get(index);
    }

    @Override
    public long getItemId(int index) {
        return getItem(index).id;
    }

    @Override
    public View getView(int index, View view, ViewGroup viewGroup) {
        if (view == null) {
            view = LayoutInflater.from(viewGroup.getContext())
                    .inflate(R.layout.model, viewGroup, false);
        }
        ((TextView) view).setText(getItem(index).label);
        return view;
    }

    void update(List<Model> models) {
        allModels.clear();
        allModels.addAll(models);
        visibleModels.clear();
        visibleModels.addAll(allModels);
        notifyDataSetChanged();
    }

    void filter(String query) {
        visibleModels.clear();
        if (query == null || query.trim().isEmpty()) {
            visibleModels.addAll(allModels);
        } else {
            String normalizedQuery = query.toLowerCase(Locale.ROOT);
            for (Model model : allModels) {
                if (model.labelSearch.contains(normalizedQuery)) {
                    visibleModels.add(model);
                }
            }
        }
        notifyDataSetChanged();
    }
}
