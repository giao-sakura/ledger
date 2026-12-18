package com.example.ledger;

import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.ledger.data.Category;
import com.example.ledger.data.ClothingItem;
import com.example.ledger.data.DiaryEntry;
import com.example.ledger.data.Money;
import com.example.ledger.data.Transaction;
import com.example.ledger.data.WishItem;
import com.example.ledger.databinding.ActivityMainBinding;
import com.example.ledger.databinding.DialogBillImportBinding;
import com.example.ledger.databinding.ItemChartRankBinding;
import com.example.ledger.ui.ChartUiState;
import com.example.ledger.ui.DiaryAdapter;
import com.example.ledger.ui.DiarySheet;
import com.example.ledger.ui.DiaryUiState;
import com.example.ledger.ui.DiaryViewModel;
import com.example.ledger.ui.EditorSheet;
import com.example.ledger.ui.LabeledDonutView;
import com.example.ledger.ui.LedgerAdapter;
import com.example.ledger.ui.LedgerUiState;
import com.example.ledger.ui.LedgerViewModel;
import com.example.ledger.ui.WechatBillParser;
import com.example.ledger.wardrobe.ClothingAdapter;
import com.example.ledger.wardrobe.ClothingSheet;
import com.example.ledger.wardrobe.OutfitAdapter;
import com.example.ledger.wardrobe.OutfitSheet;
import com.example.ledger.wardrobe.WardrobeUi;
import com.example.ledger.wardrobe.WardrobeViewModel;
import com.example.ledger.wardrobe.WishAdapter;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final int SECTION_LEDGER = 0;
    private static final int SECTION_DIARY = 1;
    private static final int SECTION_WARDROBE = 2;
    private static final int SECTION_CHARTS = 3;
    private static final int TAB_CLOTHES = 0;
    private static final int TAB_OUTFITS = 1;
    private static final int TAB_WISHES = 2;
    private static final String[] CLOTHING_CATEGORIES = {"外套", "内搭", "裤子", "裙子", "鞋子", "配饰"};

    private ActivityMainBinding binding;
    private LedgerViewModel viewModel;
    private DiaryViewModel diaryViewModel;
    private WardrobeViewModel wardrobeViewModel;
    private final LedgerAdapter adapter = new LedgerAdapter();
    private final DiaryAdapter diaryAdapter = new DiaryAdapter();
    private final ClothingAdapter clothingAdapter = new ClothingAdapter(this::editClothing);
    private final OutfitAdapter outfitAdapter = new OutfitAdapter(this::openOutfit);
    private final WishAdapter wishAdapter = new WishAdapter(new WishAdapter.Listener() {
        @Override
        public void onBought(WishItem item) {
            ClothingSheet.open(getSupportFragmentManager(), null, item.id, item.category, item.need);
        }

        @Override
        public void onDelete(WishItem item) {
            wardrobeViewModel.deleteWish(item.id);
        }
    });
    private LinearLayoutManager listLayout;
    private GridLayoutManager clothingGrid;
    private int section = SECTION_LEDGER;
    private int wardrobeTab = TAB_CLOTHES;
    private boolean syncingChart;
    private String filterCategory = "";
    private int filterSeason;
    private String filterColor = "";
    private String shownColors = null;
    private final Paint swipePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swipeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String deleteLabel;
    private LocalDate importDate;
    private boolean openGalleryAfterDate;
    private final ActivityResultLauncher<Intent> billGallery =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                    return;
                }
                readBillImages(imagesFrom(result.getData()));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        viewModel = new ViewModelProvider(this).get(LedgerViewModel.class);
        diaryViewModel = new ViewModelProvider(this).get(DiaryViewModel.class);
        wardrobeViewModel = new ViewModelProvider(this).get(WardrobeViewModel.class);
        deleteLabel = getString(R.string.delete);
        swipePaint.setColor(ContextCompat.getColor(this, R.color.swipe));
        swipeTextPaint.setColor(ContextCompat.getColor(this, R.color.white));
        swipeTextPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                14,
                getResources().getDisplayMetrics()
        ));

        binding.settingsButton.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        binding.importBills.setOnClickListener(v -> pickImportDate());
        adapter.setListener(new LedgerAdapter.Listener() {
            @Override
            public void onTransactionClick(Transaction transaction) {
                EditorSheet.open(getSupportFragmentManager(), transaction);
            }

            @Override
            public void onTransactionDelete(Transaction transaction) {
                Transaction snapshot = transaction.copy();
                viewModel.remove(snapshot);
                showUndo(snapshot);
            }
        });
        binding.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@androidx.annotation.NonNull RecyclerView recyclerView, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) {
                    adapter.closeRevealed();
                }
            }
        });
        diaryAdapter.setListener(entry -> DiarySheet.open(getSupportFragmentManager(), entry, null));
        listLayout = new LinearLayoutManager(this);
        clothingGrid = new GridLayoutManager(this, 2);
        clothingGrid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return clothingAdapter.fullSpan(position) ? 2 : 1;
            }
        });
        binding.list.setLayoutManager(listLayout);
        binding.list.setAdapter(adapter);
        attachSwipe();
        buildWardrobeFilters();

        binding.prevMonth.setOnClickListener(v -> shiftMonth(-1));
        binding.nextMonth.setOnClickListener(v -> shiftMonth(1));
        binding.monthLabel.setOnClickListener(v -> showBillRangeDialog());
        binding.rangeHint.setOnClickListener(v -> showBillRangeDialog());
        binding.todayButton.setOnClickListener(v -> {
            viewModel.goToCurrentMonth();
            diaryViewModel.goToCurrentMonth();
        });
        binding.navBills.setOnClickListener(v -> showSection(SECTION_LEDGER));
        binding.navCharts.setOnClickListener(v -> showSection(SECTION_CHARTS));
        binding.navDiary.setOnClickListener(v -> showSection(SECTION_DIARY));
        binding.navWardrobe.setOnClickListener(v -> showSection(SECTION_WARDROBE));
        binding.navAdd.setOnClickListener(v -> {
            if (section == SECTION_DIARY) {
                DiarySheet.open(getSupportFragmentManager(), null, diaryViewModel.suggestedDate());
            } else if (section == SECTION_WARDROBE) {
                openWardrobeAdd();
            } else {
                EditorSheet.open(getSupportFragmentManager(), null);
            }
        });
        setupChartPeriod();
        binding.wardrobeTabs.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            int checkedId = checkedIds.get(0);
            wardrobeTab = TAB_CLOTHES;
            if (checkedId == R.id.wardrobeOutfits) {
                wardrobeTab = TAB_OUTFITS;
            } else if (checkedId == R.id.wardrobeWishes) {
                wardrobeTab = TAB_WISHES;
            }
            binding.clothingFilters.setVisibility(wardrobeTab == TAB_CLOTHES ? View.VISIBLE : View.GONE);
            if (section == SECTION_WARDROBE) {
                applyList();
            }
        });
        binding.cityButton.setOnClickListener(v -> showCityDialog());
        binding.filterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            int checkedId = checkedIds.get(0);
            int filter = LedgerUiState.FILTER_ALL;
            if (checkedId == R.id.chipExpense) {
                filter = LedgerUiState.FILTER_EXPENSE;
            } else if (checkedId == R.id.chipIncome) {
                filter = LedgerUiState.FILTER_INCOME;
            }
            viewModel.setFilter(filter);
        });
        getSupportFragmentManager().setFragmentResultListener(EditorSheet.REQUEST, this, (requestKey, bundle) -> {
            String action = bundle.getString(EditorSheet.EXTRA_ACTION);
            if (EditorSheet.ACTION_DELETE.equals(action)) {
                Transaction transaction = viewModel.find(bundle.getLong(EditorSheet.EXTRA_ID));
                if (transaction != null) {
                    Transaction snapshot = transaction.copy();
                    viewModel.remove(snapshot);
                    showUndo(snapshot);
                }
                return;
            }
            if (EditorSheet.ACTION_SAVE.equals(action)) {
                viewModel.save(
                        bundle.getLong(EditorSheet.EXTRA_ID),
                        bundle.getInt(EditorSheet.EXTRA_TYPE),
                        bundle.getLong(EditorSheet.EXTRA_AMOUNT),
                        bundle.getString(EditorSheet.EXTRA_CATEGORY),
                        bundle.getString(EditorSheet.EXTRA_NOTE),
                        bundle.getLong(EditorSheet.EXTRA_TIME)
                );
            }
        });
        getSupportFragmentManager().setFragmentResultListener(DiarySheet.REQUEST, this, (requestKey, bundle) -> {
            String action = bundle.getString(DiarySheet.EXTRA_ACTION);
            if (DiarySheet.ACTION_DELETE.equals(action)) {
                DiaryEntry entry = diaryViewModel.find(bundle.getLong(DiarySheet.EXTRA_ID));
                if (entry != null) {
                    DiaryEntry snapshot = entry.copy();
                    diaryViewModel.remove(snapshot);
                    showDiaryUndo(snapshot);
                }
                return;
            }
            if (DiarySheet.ACTION_SAVE.equals(action)) {
                diaryViewModel.save(
                        bundle.getLong(DiarySheet.EXTRA_ID),
                        bundle.getString(DiarySheet.EXTRA_BODY),
                        bundle.getLong(DiarySheet.EXTRA_TIME)
                );
            }
        });
        viewModel.getUi().observe(this, this::render);
        viewModel.getChart().observe(this, this::renderChart);
        diaryViewModel.getUi().observe(this, this::renderDiary);
        wardrobeViewModel.getUi().observe(this, this::renderWardrobe);
        wardrobeViewModel.getNotice().observe(this, text -> {
            if (text == null || text.isEmpty()) {
                return;
            }
            Snackbar snackbar = Snackbar.make(binding.main, text, Snackbar.LENGTH_LONG);
            snackbar.setAnchorView(binding.bottomNav);
            snackbar.show();
            wardrobeViewModel.consumeNotice();
        });
        showSection(SECTION_LEDGER);
    }

    private void shiftMonth(int delta) {
        viewModel.shiftMonth(delta);
        diaryViewModel.shiftMonth(delta);
    }

    private void showSection(int next) {
        section = next;
        adapter.closeRevealed();
        boolean ledger = next == SECTION_LEDGER;
        boolean charts = next == SECTION_CHARTS;
        boolean diary = next == SECTION_DIARY;
        boolean wardrobe = next == SECTION_WARDROBE;
        int title = R.string.title;
        if (charts) {
            title = R.string.nav_charts;
        } else if (diary) {
            title = R.string.section_diary;
        } else if (wardrobe) {
            title = R.string.section_wardrobe;
        }
        binding.titleLabel.setText(title);
        binding.monthRow.setVisibility(ledger || diary ? View.VISIBLE : View.GONE);
        binding.rangeHint.setVisibility(ledger || diary ? View.VISIBLE : View.GONE);
        binding.summary.setVisibility(ledger ? View.VISIBLE : View.GONE);
        binding.filterGroup.setVisibility(ledger ? View.VISIBLE : View.GONE);
        binding.importBills.setVisibility(ledger ? View.VISIBLE : View.GONE);
        binding.wardrobePanel.setVisibility(wardrobe ? View.VISIBLE : View.GONE);
        binding.list.setVisibility(charts ? View.GONE : View.VISIBLE);
        binding.chartPanel.setVisibility(charts ? View.VISIBLE : View.GONE);
        paintNav(binding.navBills, ledger);
        paintNav(binding.navCharts, charts);
        paintNav(binding.navDiary, diary);
        paintNav(binding.navWardrobe, wardrobe);
        LedgerUiState ledgerState = viewModel.getUi().getValue();
        DiaryUiState diaryState = diaryViewModel.getUi().getValue();
        if (ledger && ledgerState != null) {
            binding.monthLabel.setText(ledgerState.monthLabel);
            binding.todayButton.setVisibility(ledgerState.showBackToToday ? View.VISIBLE : View.GONE);
        } else if (diary && diaryState != null) {
            binding.monthLabel.setText(diaryState.monthLabel);
            binding.todayButton.setVisibility(diaryState.showBackToToday ? View.VISIBLE : View.GONE);
        } else {
            binding.todayButton.setVisibility(View.GONE);
        }
        applyList();
        if (charts) {
            renderChart(viewModel.getChart().getValue());
        }
    }

    private void applyList() {
        int action = R.string.add_entry;
        if (section == SECTION_CHARTS) {
            binding.navAdd.setText(action);
            return;
        }
        if (section == SECTION_DIARY) {
            binding.list.setLayoutManager(listLayout);
            binding.list.setAdapter(diaryAdapter);
            action = R.string.add_diary;
        } else if (section == SECTION_WARDROBE) {
            if (wardrobeTab == TAB_OUTFITS) {
                binding.list.setLayoutManager(listLayout);
                binding.list.setAdapter(outfitAdapter);
                action = R.string.wardrobe_outfit;
            } else if (wardrobeTab == TAB_WISHES) {
                binding.list.setLayoutManager(listLayout);
                binding.list.setAdapter(wishAdapter);
                action = R.string.wardrobe_wish;
            } else {
                binding.list.setLayoutManager(clothingGrid);
                binding.list.setAdapter(clothingAdapter);
                action = R.string.wardrobe_add;
            }
        } else {
            binding.list.setLayoutManager(listLayout);
            binding.list.setAdapter(adapter);
        }
        binding.navAdd.setText(action);
    }

    private void paintNav(TextView view, boolean selected) {
        view.setTextColor(ContextCompat.getColor(this, selected ? R.color.income : R.color.ink_soft));
        view.setTypeface(selected ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.SANS_SERIF);
    }

    private void setupChartPeriod() {
        binding.chartPrev.setOnClickListener(v -> viewModel.shiftChart(-1));
        binding.chartNext.setOnClickListener(v -> viewModel.shiftChart(1));
        binding.chartPeriod.setOnClickListener(v -> showRangeDialog(
                viewModel.getChartStart(),
                viewModel.getChartEnd(),
                viewModel::setChartRange
        ));
        binding.chartRangeHint.setOnClickListener(v -> showRangeDialog(
                viewModel.getChartStart(),
                viewModel.getChartEnd(),
                viewModel::setChartRange
        ));
        binding.chartToday.setOnClickListener(v -> viewModel.goToCurrentChartMonth());
        binding.chartType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (syncingChart || checkedIds.isEmpty()) {
                return;
            }
            viewModel.setChartType(checkedIds.get(0) == R.id.chartIncome ? Transaction.INCOME : Transaction.EXPENSE);
        });
        syncChartType(viewModel.getChartType());
    }

    private void renderChart(ChartUiState state) {
        if (state == null) {
            return;
        }
        binding.chartPeriod.setText(state.periodLabel);
        binding.chartPeriod.setContentDescription(getString(R.string.range_description, state.periodLabel));
        binding.chartToday.setVisibility(state.showBackToToday ? View.VISIBLE : View.GONE);
        syncChartType(state.type);
        List<Category> categories = viewModel.currentCategories();
        long total = 0L;
        for (int i = 0; i < state.slices.size(); i++) {
            total += state.slices.get(i).cents;
        }
        List<LabeledDonutView.Slice> drawn = new ArrayList<>();
        StringBuilder description = new StringBuilder(state.periodLabel);
        binding.chartRanks.removeAllViews();
        for (int i = 0; i < state.slices.size(); i++) {
            ChartUiState.Slice slice = state.slices.get(i);
            Category category = Category.find(categories, slice.key);
            String shareLabel = percent(slice.cents, total);
            drawn.add(new LabeledDonutView.Slice(category.color, category.name + " " + shareLabel, slice.cents));
            description.append('，').append(category.name).append(' ').append(shareLabel);
            ItemChartRankBinding row = ItemChartRankBinding.inflate(getLayoutInflater(), binding.chartRanks, true);
            row.name.setText(category.name + " " + getString(R.string.chart_count, slice.count) + " " + shareLabel);
            row.amount.setText(Money.format(slice.cents));
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(category.color);
            row.fill.setBackground(fill);
            long share = total;
            long cents = slice.cents;
            row.track.post(() -> {
                int width = share <= 0L ? 0 : (int) (row.track.getWidth() * (cents / (double) share));
                row.fill.getLayoutParams().width = width;
                row.fill.requestLayout();
            });
        }
        binding.donut.setSlices(drawn);
        binding.donut.setContentDescription(description.toString());
        binding.chartEmpty.setVisibility(state.loaded && state.slices.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void syncChartType(int type) {
        syncingChart = true;
        int typeId = type == Transaction.INCOME ? R.id.chartIncome : R.id.chartExpense;
        if (binding.chartType.getCheckedChipId() != typeId) {
            binding.chartType.check(typeId);
        }
        syncingChart = false;
    }

    private static String percent(long cents, long total) {
        if (total <= 0L) {
            return "0.0%";
        }
        return String.format(Locale.CHINA, "%.1f%%", cents * 100.0 / total);
    }

    private void openWardrobeAdd() {
        if (wardrobeTab == TAB_OUTFITS) {
            OutfitSheet.open(getSupportFragmentManager());
        } else if (wardrobeTab == TAB_WISHES) {
            showWishDialog();
        } else {
            ClothingSheet.open(getSupportFragmentManager(), null, 0, null, null);
        }
    }

    private void render(LedgerUiState state) {
        if (state == null) {
            return;
        }
        binding.balance.setText(state.balance);
        binding.balance.setTextColor(ContextCompat.getColor(
                this,
                state.balanceNegative ? R.color.on_cover_negative : R.color.on_cover
        ));
        binding.income.setText(state.income);
        binding.expense.setText(state.expense);
        binding.summary.setContentDescription(getString(
                R.string.summary_description,
                state.balance,
                state.income,
                state.expense
        ));
        if (state.daily.isEmpty()) {
            binding.dailyLabel.setVisibility(View.GONE);
        } else {
            binding.dailyLabel.setVisibility(View.VISIBLE);
            binding.dailyLabel.setText(state.daily);
        }
        if (section == SECTION_LEDGER) {
            binding.monthLabel.setText(state.monthLabel);
            binding.todayButton.setVisibility(state.showBackToToday ? View.VISIBLE : View.GONE);
            binding.monthLabel.setContentDescription(getString(R.string.range_description, state.monthLabel));
        }
        int expected = R.id.chipAll;
        if (state.filter == LedgerUiState.FILTER_EXPENSE) {
            expected = R.id.chipExpense;
        } else if (state.filter == LedgerUiState.FILTER_INCOME) {
            expected = R.id.chipIncome;
        }
        if (binding.filterGroup.getCheckedChipId() != expected) {
            binding.filterGroup.check(expected);
        }
        adapter.setCategories(viewModel.currentCategories());
        adapter.submit(state.rows);
    }

    private void renderDiary(DiaryUiState state) {
        if (state == null) {
            return;
        }
        if (section == SECTION_DIARY) {
            binding.monthLabel.setText(state.monthLabel);
            binding.todayButton.setVisibility(state.showBackToToday ? View.VISIBLE : View.GONE);
            binding.monthLabel.setContentDescription(getString(R.string.range_description, state.monthLabel));
        }
        diaryAdapter.submit(state.rows);
    }

    private void renderWardrobe(WardrobeUi state) {
        if (state == null) {
            return;
        }
        renderColorFilter(state.colors);
        clothingAdapter.submit(state.clothes, state.loaded);
        outfitAdapter.submit(state.outfits, state.loaded);
        wishAdapter.submit(state.wishes, state.loaded);
        if (state.city == null || state.city.isEmpty()) {
            binding.cityButton.setText(R.string.city_unset);
        } else {
            binding.cityButton.setText(getString(R.string.city_set, state.city));
        }
    }

    private void showBillRangeDialog() {
        showRangeDialog(viewModel.getRangeStart(), viewModel.getRangeEnd(), (start, end) -> {
            viewModel.setRange(start, end);
            diaryViewModel.setRange(start, end);
        });
    }

    private void showRangeDialog(
            LocalDate initialStart,
            LocalDate initialEnd,
            java.util.function.BiConsumer<LocalDate, LocalDate> onSave
    ) {
        View form = getLayoutInflater().inflate(R.layout.dialog_range, null);
        TextView startValue = form.findViewById(R.id.startValue);
        TextView endValue = form.findViewById(R.id.endValue);
        TextView rangeError = form.findViewById(R.id.rangeError);
        LocalDate[] draftStart = new LocalDate[]{initialStart};
        LocalDate[] draftEnd = new LocalDate[]{initialEnd};
        startValue.setText(formatFullDate(draftStart[0]));
        endValue.setText(formatFullDate(draftEnd[0]));
        startValue.setOnClickListener(v -> pickRangeDate(draftStart[0], date -> {
            draftStart[0] = date;
            startValue.setText(formatFullDate(date));
            rangeError.setVisibility(View.GONE);
        }));
        endValue.setOnClickListener(v -> pickRangeDate(draftEnd[0], date -> {
            draftEnd[0] = date;
            endValue.setText(formatFullDate(date));
            rangeError.setVisibility(View.GONE);
        }));
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.pick_range)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (draftEnd[0].isBefore(draftStart[0])) {
                rangeError.setVisibility(View.VISIBLE);
                return;
            }
            onSave.accept(draftStart[0], draftEnd[0]);
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void pickRangeDate(LocalDate current, java.util.function.Consumer<LocalDate> onPicked) {
        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, day) -> onPicked.accept(LocalDate.of(year, month + 1, day)),
                current.getYear(),
                current.getMonthValue() - 1,
                current.getDayOfMonth()
        );
        picker.show();
    }

    private String formatFullDate(LocalDate date) {
        return getString(R.string.year_month_day, date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    private void editClothing(ClothingItem item) {
        ClothingSheet.open(getSupportFragmentManager(), item, 0, null, null);
    }

    private void openOutfit(WardrobeUi.OutfitCard card) {
        String message = card.weather == null || card.weather.isEmpty()
                ? getString(R.string.outfit_unplanned)
                : card.weather;
        new MaterialAlertDialogBuilder(this)
                .setTitle(card.outfit.name)
                .setMessage(message)
                .setPositiveButton(R.string.outfit_plan, (dialog, which) -> pickPlanDate(card))
                .setNeutralButton(R.string.delete, (dialog, which) -> wardrobeViewModel.deleteOutfit(card.outfit))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickPlanDate(WardrobeUi.OutfitCard card) {
        LocalDate current = LocalDate.now();
        if (card.plan != null && card.plan.planDate != null) {
            current = LocalDate.parse(card.plan.planDate);
        }
        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, day) -> wardrobeViewModel.plan(card.outfit.id, LocalDate.of(year, month + 1, day)),
                current.getYear(),
                current.getMonthValue() - 1,
                current.getDayOfMonth()
        );
        picker.show();
    }

    private void showCityDialog() {
        EditText input = new EditText(this);
        WardrobeUi state = wardrobeViewModel.getUi().getValue();
        input.setText(state == null || state.city == null ? "" : state.city);
        input.setHint(R.string.city_hint);
        input.setSingleLine(true);
        input.setTextColor(ContextCompat.getColor(this, R.color.ink));
        int pad = Math.round(14 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);
        input.setBackgroundResource(R.drawable.bg_input);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        int side = Math.round(24 * getResources().getDisplayMetrics().density);
        frame.setPadding(side, pad, side, 0);
        frame.addView(input);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.city_title)
                .setView(frame)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> wardrobeViewModel.setCity(input.getText().toString()))
                .show();
    }

    private void showWishDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_wish, null);
        EditText need = form.findViewById(R.id.wishNeed);
        ChipGroup categories = form.findViewById(R.id.wishCategories);
        for (int i = 0; i < CLOTHING_CATEGORIES.length; i++) {
            Chip chip = filterChip(CLOTHING_CATEGORIES[i], CLOTHING_CATEGORIES[i]);
            categories.addView(chip);
            if (i == 0) {
                chip.setChecked(true);
            }
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.wish_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = need.getText().toString().trim();
            if (text.isEmpty()) {
                need.setError(getString(R.string.wish_need_error));
                return;
            }
            Chip checked = categories.findViewById(categories.getCheckedChipId());
            String category = checked == null ? CLOTHING_CATEGORIES[0] : checked.getText().toString();
            wardrobeViewModel.saveWish(text, category);
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void buildWardrobeFilters() {
        String[] categories = new String[CLOTHING_CATEGORIES.length + 1];
        categories[0] = getString(R.string.filter_all);
        System.arraycopy(CLOTHING_CATEGORIES, 0, categories, 1, CLOTHING_CATEGORIES.length);
        String[] categoryValues = new String[categories.length];
        categoryValues[0] = "";
        System.arraycopy(CLOTHING_CATEGORIES, 0, categoryValues, 1, CLOTHING_CATEGORIES.length);
        fillFilter(binding.categoryFilter, categories, categoryValues);

        fillFilter(
                binding.seasonFilter,
                new String[]{getString(R.string.filter_all), "春", "夏", "秋", "冬"},
                new Integer[]{0, ClothingItem.SPRING, ClothingItem.SUMMER, ClothingItem.AUTUMN, ClothingItem.WINTER}
        );
    }

    private void renderColorFilter(List<String> colors) {
        if (colors == null) {
            colors = new ArrayList<>();
        }
        StringBuilder joined = new StringBuilder();
        boolean missing = !filterColor.isEmpty();
        for (int i = 0; i < colors.size(); i++) {
            joined.append('\n').append(colors.get(i));
            if (filterColor.equals(colors.get(i))) {
                missing = false;
            }
        }
        String key = joined.toString();
        if (key.equals(shownColors) && !missing) {
            return;
        }
        shownColors = key;
        if (missing) {
            filterColor = "";
        }
        ChipGroup group = binding.colorFilter;
        group.setOnCheckedStateChangeListener(null);
        group.removeAllViews();
        addColorChip(group, getString(R.string.filter_all), "");
        for (int i = 0; i < colors.size(); i++) {
            addColorChip(group, colors.get(i), colors.get(i));
        }
        group.setOnCheckedStateChangeListener((chips, checkedIds) -> {
            if (checkedIds.isEmpty() || wardrobeViewModel == null) {
                return;
            }
            Chip chip = chips.findViewById(checkedIds.get(0));
            if (chip == null || !(chip.getTag() instanceof String)) {
                return;
            }
            filterColor = (String) chip.getTag();
            wardrobeViewModel.filter(filterCategory, filterSeason, filterColor);
        });
        if (missing) {
            wardrobeViewModel.filter(filterCategory, filterSeason, filterColor);
        }
    }

    private void addColorChip(ChipGroup group, String label, String value) {
        Chip chip = filterChip(label, value);
        group.addView(chip);
        if (value.equals(filterColor)) {
            chip.setChecked(true);
        }
    }

    private void fillFilter(ChipGroup group, String[] labels, Object[] values) {
        for (int i = 0; i < labels.length; i++) {
            Chip chip = filterChip(labels[i], values[i]);
            group.addView(chip);
            if (i == 0) {
                chip.setChecked(true);
            }
        }
        group.setOnCheckedStateChangeListener((chips, checkedIds) -> {
            if (checkedIds.isEmpty() || wardrobeViewModel == null) {
                return;
            }
            Chip chip = chips.findViewById(checkedIds.get(0));
            if (chip == null) {
                return;
            }
            if (group.getId() == R.id.seasonFilter && chip.getTag() instanceof Integer) {
                filterSeason = (Integer) chip.getTag();
            } else if (group.getId() == R.id.colorFilter && chip.getTag() instanceof String) {
                filterColor = (String) chip.getTag();
            } else if (chip.getTag() instanceof String) {
                filterCategory = (String) chip.getTag();
            }
            wardrobeViewModel.filter(filterCategory, filterSeason, filterColor);
        });
    }

    private Chip filterChip(String label, Object value) {
        Chip chip = new Chip(this, null, com.google.android.material.R.attr.chipStyle);
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setCheckedIconVisible(false);
        chip.setEnsureMinTouchTargetSize(false);
        chip.setTag(value);
        return chip;
    }

    private void showDiaryUndo(DiaryEntry snapshot) {
        Snackbar snackbar = Snackbar.make(binding.main, R.string.deleted, Snackbar.LENGTH_LONG);
        snackbar.setAnchorView(binding.bottomNav);
        snackbar.setActionTextColor(ContextCompat.getColor(this, R.color.income));
        snackbar.setAction(R.string.undo, v -> diaryViewModel.restore(snapshot));
        snackbar.show();
    }

    private void showUndo(Transaction snapshot) {
        Snackbar snackbar = Snackbar.make(binding.main, R.string.deleted, Snackbar.LENGTH_LONG);
        snackbar.setAnchorView(binding.bottomNav);
        snackbar.setActionTextColor(ContextCompat.getColor(this, R.color.income));
        snackbar.setAction(R.string.undo, v -> viewModel.restore(snapshot));
        snackbar.show();
    }

    private void pickImportDate() {
        openGalleryAfterDate = false;
        LocalDate current = importDate == null ? LocalDate.now() : importDate;
        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, day) -> {
                    importDate = LocalDate.of(year, month + 1, day);
                    openGalleryAfterDate = true;
                },
                current.getYear(),
                current.getMonthValue() - 1,
                current.getDayOfMonth()
        );
        picker.setOnDismissListener(dialog -> {
            if (!openGalleryAfterDate || isFinishing()) {
                return;
            }
            openGalleryAfterDate = false;
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                billGallery.launch(intent);
            } catch (RuntimeException ignored) {
                Snackbar.make(binding.main, R.string.import_failed, Snackbar.LENGTH_LONG)
                        .setAnchorView(binding.bottomNav)
                        .show();
            }
        });
        picker.show();
    }

    private List<Uri> imagesFrom(Intent data) {
        List<Uri> uris = new ArrayList<>();
        if (data == null) {
            return uris;
        }
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) {
                    uris.add(uri);
                }
            }
        }
        if (uris.isEmpty() && data.getData() != null) {
            uris.add(data.getData());
        }
        return uris;
    }

    private void readBillImages(List<Uri> uris) {
        if (uris == null || uris.isEmpty() || importDate == null) {
            return;
        }
        LocalDate date = importDate;
        new Thread(() -> {
            List<Bitmap> bitmaps = new ArrayList<>();
            for (int i = 0; i < uris.size(); i++) {
                Bitmap bitmap = decodeBillImage(uris.get(i));
                if (bitmap != null) {
                    bitmaps.add(bitmap);
                }
            }
            runOnUiThread(() -> {
                if (isFinishing()) {
                    recycleBitmaps(bitmaps);
                    return;
                }
                if (bitmaps.isEmpty()) {
                    Snackbar.make(binding.main, R.string.import_failed, Snackbar.LENGTH_LONG)
                            .setAnchorView(binding.bottomNav)
                            .show();
                    return;
                }
                recognizeBillImages(bitmaps, date, 0, new ArrayList<>());
            });
        }, "bill-import").start();
    }

    private void recycleBitmaps(List<Bitmap> bitmaps) {
        for (int i = 0; i < bitmaps.size(); i++) {
            bitmaps.get(i).recycle();
        }
    }

    private Bitmap decodeBillImage(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(input, null, bounds);
            }
            int sample = 1;
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            while (largest / sample > 2000) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(input, null, options);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private void recognizeBillImages(
            List<Bitmap> bitmaps,
            LocalDate date,
            int index,
            List<WechatBillParser.Bill> collected
    ) {
        if (index >= bitmaps.size()) {
            viewModel.transactionsOn(date, existing -> showBillImport(date, collected, existing));
            return;
        }
        Bitmap bitmap = bitmaps.get(index);
        InputImage image = InputImage.fromBitmap(bitmap, 0);
        TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build())
                .process(image)
                .addOnSuccessListener(this, text -> {
                    bitmap.recycle();
                    collected.addAll(WechatBillParser.parse(piecesOf(text), viewModel.currentCategories()));
                    recognizeBillImages(bitmaps, date, index + 1, collected);
                })
                .addOnFailureListener(this, error -> {
                    bitmap.recycle();
                    recognizeBillImages(bitmaps, date, index + 1, collected);
                });
    }

    private List<WechatBillParser.Piece> piecesOf(Text text) {
        List<WechatBillParser.Piece> pieces = new ArrayList<>();
        List<Text.TextBlock> blocks = text.getTextBlocks();
        for (int i = 0; i < blocks.size(); i++) {
            List<Text.Line> lines = blocks.get(i).getLines();
            for (int j = 0; j < lines.size(); j++) {
                Text.Line line = lines.get(j);
                Rect box = line.getBoundingBox();
                int height = box == null ? 0 : box.height();
                int x = box == null ? 0 : box.centerX();
                int y = box == null ? pieces.size() * 80 : box.centerY();
                pieces.add(new WechatBillParser.Piece(line.getText(), x, y, height));
            }
        }
        return pieces;
    }

    private void showBillImport(LocalDate date, List<WechatBillParser.Bill> bills, List<Transaction> existing) {
        if (isFinishing()) {
            return;
        }
        DialogBillImportBinding form = DialogBillImportBinding.inflate(getLayoutInflater());
        form.importDate.setText(formatFullDate(date));
        List<Transaction> remaining = new ArrayList<>(existing == null ? new ArrayList<>() : existing);
        List<CheckBox> boxes = new ArrayList<>();
        if (bills.isEmpty()) {
            form.importEmpty.setVisibility(View.VISIBLE);
        }
        for (int i = 0; i < bills.size(); i++) {
            WechatBillParser.Bill bill = bills.get(i);
            int match = indexOfSameBill(remaining, bill);
            boolean already = match >= 0;
            if (already) {
                remaining.remove(match);
            }
            Transaction claimed = new Transaction();
            claimed.type = bill.type;
            claimed.amountCents = bill.amountCents;
            claimed.categoryKey = bill.categoryKey;
            claimed.note = bill.note;
            remaining.add(claimed);
            CheckBox box = new CheckBox(this);
            box.setText(billLabel(bill, already));
            box.setChecked(!already);
            box.setTextColor(ContextCompat.getColor(this, R.color.ink));
            box.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            box.setTag(bill);
            form.importRows.addView(box);
            boxes.add(box);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.import_bills_title)
                .setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> saveImportedBills(date, boxes))
                .show();
    }

    private void saveImportedBills(LocalDate date, List<CheckBox> boxes) {
        List<Transaction> chosen = new ArrayList<>();
        long occurredAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (int i = 0; i < boxes.size(); i++) {
            CheckBox box = boxes.get(i);
            if (!box.isChecked() || !(box.getTag() instanceof WechatBillParser.Bill)) {
                continue;
            }
            WechatBillParser.Bill bill = (WechatBillParser.Bill) box.getTag();
            Transaction transaction = new Transaction();
            transaction.type = bill.type;
            transaction.amountCents = bill.amountCents;
            transaction.categoryKey = bill.categoryKey;
            transaction.note = bill.note;
            transaction.occurredAt = occurredAt;
            chosen.add(transaction);
        }
        if (chosen.isEmpty()) {
            Snackbar.make(binding.main, R.string.import_none, Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.bottomNav)
                    .show();
            return;
        }
        Collections.reverse(chosen);
        viewModel.importBills(chosen, date);
        Snackbar.make(binding.main, getString(R.string.import_done, chosen.size()), Snackbar.LENGTH_LONG)
                .setAnchorView(binding.bottomNav)
                .show();
    }

    private int indexOfSameBill(List<Transaction> existing, WechatBillParser.Bill bill) {
        for (int i = 0; i < existing.size(); i++) {
            Transaction item = existing.get(i);
            String note = item.note == null ? "" : item.note;
            if (item.type == bill.type
                    && item.amountCents == bill.amountCents
                    && bill.categoryKey.equals(item.categoryKey)
                    && bill.note.equals(note)) {
                return i;
            }
        }
        return -1;
    }

    private String billLabel(WechatBillParser.Bill bill, boolean already) {
        StringBuilder label = new StringBuilder(bill.categoryName);
        if (!bill.note.isEmpty()) {
            label.append("  ").append(bill.note);
        }
        label.append("  ").append(Money.formatChange(bill.type, bill.amountCents));
        if (already) {
            label.append("  ").append(getString(R.string.import_existing));
        }
        return label.toString();
    }

    private void attachSwipe() {
        ItemTouchHelper helper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                0,
                ItemTouchHelper.START | ItemTouchHelper.END
        ) {
            @Override
            public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public int getSwipeDirs(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
                int position = viewHolder.getBindingAdapterPosition();
                if (section != SECTION_DIARY) {
                    return 0;
                }
                boolean canSwipe = diaryAdapter.canSwipe(position);
                if (!canSwipe) {
                    return 0;
                }
                return super.getSwipeDirs(recyclerView, viewHolder);
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getBindingAdapterPosition();
                if (section != SECTION_DIARY) {
                    if (position != RecyclerView.NO_POSITION) {
                        adapter.notifyItemChanged(position);
                    }
                    return;
                }
                if (section == SECTION_DIARY) {
                    DiaryEntry entry = diaryAdapter.entryAt(position);
                    if (entry == null) {
                        if (position != RecyclerView.NO_POSITION) {
                            diaryAdapter.notifyItemChanged(position);
                        }
                        return;
                    }
                    DiaryEntry snapshot = entry.copy();
                    binding.list.post(() -> {
                        diaryViewModel.remove(snapshot);
                        showDiaryUndo(snapshot);
                    });
                    return;
                }
            }

            @Override
            public void onChildDraw(
                    Canvas canvas,
                    RecyclerView recyclerView,
                    RecyclerView.ViewHolder viewHolder,
                    float dX,
                    float dY,
                    int actionState,
                    boolean isCurrentlyActive
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    View item = viewHolder.itemView;
                    canvas.drawRect(item.getLeft(), item.getTop(), item.getRight(), item.getBottom(), swipePaint);
                    if (Math.abs(dX) > 48f * getResources().getDisplayMetrics().density) {
                        swipeTextPaint.setTextAlign(dX > 0 ? Paint.Align.LEFT : Paint.Align.RIGHT);
                        float x = dX > 0
                                ? item.getLeft() + 24f * getResources().getDisplayMetrics().density
                                : item.getRight() - 24f * getResources().getDisplayMetrics().density;
                        float y = item.getTop() + item.getHeight() / 2f
                                - (swipeTextPaint.descent() + swipeTextPaint.ascent()) / 2f;
                        canvas.drawText(deleteLabel, x, y, swipeTextPaint);
                    }
                }
                super.onChildDraw(canvas, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
            }
        });
        helper.attachToRecyclerView(binding.list);
    }
}
