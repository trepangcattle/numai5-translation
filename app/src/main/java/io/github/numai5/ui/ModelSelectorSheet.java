package io.github.numai5.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import java.util.ArrayList;
import java.util.List;
import io.github.numai5.R;
import io.github.numai5.data.ConfigManager;
import io.github.numai5.provider.ModelDef;
import io.github.numai5.provider.ModelCatalog;
import io.github.numai5.provider.Provider;

/**
 * 模型选择器 BottomSheet：按供应商分组展示（不限供应商个数），每模型显示能力图标。
 * 默认模型带「默认」徽标。
 */
public class ModelSelectorSheet extends BottomSheetDialogFragment {

    public interface OnModelSelectedListener {
        void onSelected(ModelDef model);
    }

    private OnModelSelectedListener listener;
    private List<Object> items = new ArrayList<>(); // String(section) 或 ModelDef

    public void setListener(OnModelSelectedListener l) {
        this.listener = l;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_models, container, false);
        RecyclerView list = view.findViewById(R.id.modelsList);
        list.setLayoutManager(new LinearLayoutManager(getContext()));

        String defaultModelId = ConfigManager.getInstance(getContext()).getConfig().defaultModelId;
        ModelDef defaultModel = (defaultModelId != null && defaultModelId.length() > 0)
                ? ModelCatalog.getInstance().getModel(defaultModelId) : null;
        String defaultUid = defaultModel != null ? defaultModel.uid() : defaultModelId;

        // 按供应商分组（与 ModelCatalog 一致：已配置供应商与默认模型优先，未配置预设排后）
        // 只列对话模型：绘图模型（🎨）在「AI 绘图」页里单独选，避免在这里误选后对话失败
        items.clear();
        List<Provider> providers = ModelCatalog.getInstance().getProvidersSorted();
        for (Provider p : providers) {
            List<ModelDef> models = ModelCatalog.getInstance().getModelsByProvider(p.id);
            ModelDef first = null;
            List<ModelDef> chatModels = new ArrayList<>();
            for (ModelDef m : models) {
                if (m == null || m.isImageGen()) continue;
                if (defaultModel != null && first == null && defaultModel.uid().equals(m.uid())) {
                    first = m;
                } else {
                    chatModels.add(m);
                }
            }
            if (first != null) chatModels.add(0, first);
            if (chatModels.isEmpty()) continue;
            items.add(p.displayName());
            items.addAll(chatModels);
        }
        if (items.isEmpty()) {
            items.add(getString(R.string.no_models_hint));
        }

        list.setAdapter(new ModelAdapter(items, defaultUid));
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (!(dialog instanceof BottomSheetDialog)) return;
        View sheet = ((BottomSheetDialog) dialog)
                .findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int maxHeight = (int) (screenHeight * 0.75f);
        BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
        behavior.setMaxHeight(maxHeight);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.requestLayout();
    }

    class ModelAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<Object> items;
        private final String defaultId;

        ModelAdapter(List<Object> items, String defaultId) {
            this.items = items;
            this.defaultId = defaultId;
        }

        @Override
        public int getItemCount() { return items.size(); }

        @Override
        public int getItemViewType(int position) {
            return items.get(position) instanceof String ? 0 : 1;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == 0) {
                TextView tv = new TextView(parent.getContext());
                tv.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                tv.setPadding(16, 16, 16, 4);
                tv.setTextSize(12f);
                tv.setTextColor(0xFF888888);
                tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
                return new SectionVH(tv);
            }
            return new ModelVH(inflater.inflate(R.layout.item_model, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object item = items.get(position);
            if (holder instanceof SectionVH) {
                ((SectionVH) holder).bind((String) item);
            } else {
                ModelDef model = (ModelDef) item;
                ((ModelVH) holder).bind(model, model.uid().equals(defaultId));
                ((ModelVH) holder).itemView.setOnClickListener(v -> {
                    if (listener != null) listener.onSelected(model);
                    dismiss();
                });
            }
        }

        class SectionVH extends RecyclerView.ViewHolder {
            SectionVH(View v) { super(v); }
            void bind(String title) { ((TextView) itemView).setText(title); }
        }

        class ModelVH extends RecyclerView.ViewHolder {
            TextView name, meta, badge;
            ModelVH(View v) {
                super(v);
                name = v.findViewById(R.id.modelName);
                meta = v.findViewById(R.id.modelMeta);
                badge = v.findViewById(R.id.defaultBadge);
            }
            void bind(ModelDef model, boolean isDefault) {
                name.setText(model.displayName);
                StringBuilder sb = new StringBuilder();
                sb.append(model.id);
                if (model.isThinking()) sb.append("  🧠");
                if (model.isVision()) sb.append("  📷");
                if (model.supportsTools) sb.append("  🔧");
                meta.setText(sb.toString());
                badge.setVisibility(isDefault ? View.VISIBLE : View.GONE);
            }
        }
    }
}
