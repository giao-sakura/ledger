package com.example.ledger.ui;

import android.app.DatePickerDialog;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import androidx.activity.OnBackPressedCallback;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;

import com.example.ledger.R;
import com.example.ledger.data.Category;
import com.example.ledger.data.Money;
import com.example.ledger.data.Transaction;
import com.example.ledger.databinding.SheetEditorBinding;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EditorSheet extends BottomSheetDialogFragment {
    public static final String REQUEST = "ledger.editor";
    public static final String EXTRA_ACTION = "action";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_TYPE = "type";
    public static final String EXTRA_AMOUNT = "amount";
    public static final String EXTRA_CATEGORY = "category";
    public static final String EXTRA_NOTE = "note";
    public static final String EXTRA_TIME = "time";
    public static final String ACTION_SAVE = "save";
    public static final String ACTION_DELETE = "delete";

    private SheetEditorBinding binding;
    private final Map<Integer, String> keyByChipId = new HashMap<>();
    private LedgerViewModel ledgerViewModel;
    private List<Category> catalog = new ArrayList<>();
    private boolean chipsReady;
    private long id;
    private long originalAt;
    private int currentType = Transaction.EXPENSE;
    private String selectedKey;
    private LocalDate selectedDate = LocalDate.now();
    private String expression = "";
    private boolean evaluated;
    private PopupWindow calculator;
    private boolean backHooked;

    public static void open(androidx.fragment.app.FragmentManager manager, @Nullable Transaction transaction) {
        EditorSheet sheet = new EditorSheet();
        Bundle args = new Bundle();
        if (transaction != null) {
            args.putLong(EXTRA_ID, transaction.id);
            args.putInt(EXTRA_TYPE, transaction.type);
            args.putLong(EXTRA_AMOUNT, transaction.amountCents);
            args.putString(EXTRA_CATEGORY, transaction.categoryKey);
            args.putString(EXTRA_NOTE, transaction.note);
            args.putLong(EXTRA_TIME, transaction.occurredAt);
        }
        sheet.setArguments(args);
        sheet.show(manager, "editor");
    }

    @Override
    public int getTheme() {
        return R.style.Theme_Ledger_BottomSheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = SheetEditorBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Bundle args = getArguments() == null ? new Bundle() : getArguments();
        id = args.getLong(EXTRA_ID);
        originalAt = args.getLong(EXTRA_TIME);
        int initialType = args.getInt(EXTRA_TYPE, Transaction.EXPENSE);
        if (initialType != Transaction.INCOME) {
            initialType = Transaction.EXPENSE;
        }
        String initialCategory = args.getString(EXTRA_CATEGORY);
        ZoneId zone = ZoneId.systemDefault();
        selectedDate = originalAt > 0
                ? Instant.ofEpochMilli(originalAt).atZone(zone).toLocalDate()
                : LocalDate.now(zone);

        binding.title.setText(id > 0 ? R.string.edit_entry : R.string.new_entry);
        binding.deleteButton.setVisibility(id > 0 ? View.VISIBLE : View.GONE);
        long amount = args.getLong(EXTRA_AMOUNT);
        if (amount > 0) {
            String plain = Money.evaluate(Money.plain(amount));
            expression = plain == null ? "" : plain;
        }
        renderExpression();
        bindKeys();
        String note = args.getString(EXTRA_NOTE);
        if (note != null) {
            binding.note.setText(note);
        }
        currentType = initialType;
        selectedKey = initialCategory;
        binding.typeToggle.check(initialType == Transaction.INCOME ? R.id.typeIncome : R.id.typeExpense);
        tintAmount(currentType);
        renderDate();
        binding.typeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || binding == null) {
                return;
            }
            int type = checkedId == R.id.typeIncome ? Transaction.INCOME : Transaction.EXPENSE;
            if (type == currentType) {
                return;
            }
            currentType = type;
            tintAmount(type);
            bindCategories(type, null);
        });
        binding.categories.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            String key = keyByChipId.get(checkedIds.get(0));
            if (key != null) {
                selectedKey = key;
            }
        });
        ledgerViewModel = new ViewModelProvider(requireActivity()).get(LedgerViewModel.class);
        ledgerViewModel.getCategories().observe(getViewLifecycleOwner(), list -> {
            catalog = list == null ? new ArrayList<>() : list;
            if (!chipsReady && binding != null) {
                chipsReady = true;
                bindCategories(currentType, selectedKey);
            }
        });
        binding.dateRow.setOnClickListener(v -> pickDate());
        binding.saveButton.setOnClickListener(v -> save());
        binding.deleteButton.setOnClickListener(v -> confirmDelete());
        binding.amountRow.setOnClickListener(v -> showCalculator());
        binding.content.setOnClickListener(v -> hideCalculator());
        binding.note.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                showSystemKeyboard();
            }
        });
        ViewGroup keypadParent = (ViewGroup) binding.keypad.getParent();
        keypadParent.removeView(binding.keypad);
        binding.keypad.setVisibility(View.VISIBLE);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
            FrameLayout bottom = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottom != null) {
                BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottom);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            hookBack(dialog);
        }
    }

    private void hookBack(BottomSheetDialog dialog) {
        if (backHooked) {
            return;
        }
        backHooked = true;
        dialog.getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (calculator != null && calculator.isShowing()) {
                    hideCalculator();
                    return;
                }
                setEnabled(false);
                dialog.getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    private void showCalculator() {
        if (binding == null || getDialog() == null || getDialog().getWindow() == null) {
            return;
        }
        getDialog().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        InputMethodManager manager = inputMethod();
        if (manager != null) {
            manager.hideSoftInputFromWindow(binding.getRoot().getWindowToken(), 0);
        }
        binding.note.clearFocus();
        if (calculator != null && calculator.isShowing()) {
            return;
        }
        if (calculator == null) {
            calculator = new PopupWindow(
                    binding.keypad,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    false
            );
            calculator.setAnimationStyle(android.R.style.Animation_InputMethod);
            calculator.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            calculator.setFocusable(false);
            calculator.setOutsideTouchable(false);
            calculator.setClippingEnabled(false);
        }
        View decor = getDialog().getWindow().getDecorView();
        decor.post(() -> {
            if (binding == null || calculator == null || calculator.isShowing() || getDialog() == null) {
                return;
            }
            int width = decor.getWidth();
            binding.keypad.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            );
            liftSheet(binding.keypad.getMeasuredHeight());
            calculator.showAtLocation(decor, Gravity.BOTTOM, 0, 0);
        });
    }

    private void hideCalculator() {
        if (calculator != null && calculator.isShowing()) {
            calculator.dismiss();
        }
        liftSheet(0);
    }

    private void liftSheet(int bottom) {
        if (!(getDialog() instanceof BottomSheetDialog)) {
            return;
        }
        FrameLayout sheet = getDialog().findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setPadding(0, 0, 0, bottom);
        }
    }

    private void showSystemKeyboard() {
        if (binding == null) {
            return;
        }
        hideCalculator();
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        binding.note.requestFocus();
        binding.note.post(() -> {
            if (binding == null) {
                return;
            }
            InputMethodManager manager = inputMethod();
            if (manager != null) {
                manager.showSoftInput(binding.note, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private InputMethodManager inputMethod() {
        return (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    @Override
    public void onDestroyView() {
        if (calculator != null) {
            calculator.dismiss();
            calculator = null;
        }
        binding = null;
        super.onDestroyView();
    }

    private void bindKeys() {
        binding.key0.setOnClickListener(v -> appendDigit('0'));
        binding.key1.setOnClickListener(v -> appendDigit('1'));
        binding.key2.setOnClickListener(v -> appendDigit('2'));
        binding.key3.setOnClickListener(v -> appendDigit('3'));
        binding.key4.setOnClickListener(v -> appendDigit('4'));
        binding.key5.setOnClickListener(v -> appendDigit('5'));
        binding.key6.setOnClickListener(v -> appendDigit('6'));
        binding.key7.setOnClickListener(v -> appendDigit('7'));
        binding.key8.setOnClickListener(v -> appendDigit('8'));
        binding.key9.setOnClickListener(v -> appendDigit('9'));
        binding.keyDot.setOnClickListener(v -> appendDot());
        binding.keyAdd.setOnClickListener(v -> appendOperator('+'));
        binding.keySubtract.setOnClickListener(v -> appendOperator('-'));
        binding.keyDelete.setOnClickListener(v -> backspace());
        binding.keyEquals.setOnClickListener(v -> equals());
        binding.keypad.setClipToOutline(true);
    }

    private void appendDigit(char digit) {
        if (evaluated) {
            expression = "";
            evaluated = false;
        }
        if (expression.length() >= 48) {
            return;
        }
        String number = currentNumber();
        if (number.contains(".")) {
            if (number.length() - number.indexOf('.') - 1 >= 2) {
                return;
            }
        } else if (number.length() >= 8) {
            return;
        }
        if ("0".equals(number)) {
            expression = expression.substring(0, expression.length() - 1);
        }
        expression += digit;
        renderExpression();
    }

    private void appendDot() {
        if (evaluated) {
            expression = "";
            evaluated = false;
        }
        String number = currentNumber();
        if (number.contains(".")) {
            return;
        }
        if (number.isEmpty()) {
            expression += "0";
        }
        expression += ".";
        renderExpression();
    }

    private void appendOperator(char operator) {
        if (expression.isEmpty()) {
            return;
        }
        evaluated = false;
        if (expression.endsWith(".")) {
            expression = expression.substring(0, expression.length() - 1);
        }
        if (expression.endsWith("+") || expression.endsWith("-")) {
            expression = expression.substring(0, expression.length() - 1) + operator;
        } else {
            expression += operator;
        }
        renderExpression();
    }

    private void backspace() {
        evaluated = false;
        if (!expression.isEmpty()) {
            expression = expression.substring(0, expression.length() - 1);
        }
        renderExpression();
    }

    private void equals() {
        String result = Money.evaluate(expression);
        if (result == null) {
            if (binding != null) {
                binding.amountError.setVisibility(View.VISIBLE);
            }
            return;
        }
        expression = result;
        evaluated = true;
        renderExpression();
    }

    private String currentNumber() {
        int cut = Math.max(expression.lastIndexOf('+'), expression.lastIndexOf('-'));
        return cut < 0 ? expression : expression.substring(cut + 1);
    }

    private void renderExpression() {
        if (binding == null) {
            return;
        }
        binding.amount.setText(expression);
        binding.amountError.setVisibility(View.GONE);
    }

    private void tintAmount(int type) {
        if (binding == null) {
            return;
        }
        int color = requireContext().getColor(type == Transaction.INCOME ? R.color.income : R.color.expense);
        binding.amount.setTextColor(color);
        binding.currency.setTextColor(color);
    }

    private void bindCategories(int type, @Nullable String preferredKey) {
        if (binding == null) {
            return;
        }
        binding.categories.removeAllViews();
        keyByChipId.clear();
        List<Category> categories = Category.ofType(catalog, type);
        String key = preferredKey;
        boolean found = false;
        if (key != null) {
            for (int i = 0; i < categories.size(); i++) {
                if (categories.get(i).key.equals(key)) {
                    found = true;
                    break;
                }
            }
        }
        if (!found) {
            key = categories.isEmpty() ? null : categories.get(0).key;
        }
        selectedKey = key;
        for (int i = 0; i < categories.size(); i++) {
            Category category = categories.get(i);
            Chip chip = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
            chip.setId(View.generateViewId());
            chip.setText(category.name);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setEnsureMinTouchTargetSize(false);
            keyByChipId.put(chip.getId(), category.key);
            binding.categories.addView(chip);
            if (category.key.equals(selectedKey)) {
                chip.setChecked(true);
            }
        }
        Chip addChip = new Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle);
        addChip.setText(R.string.new_category);
        addChip.setCheckable(false);
        addChip.setCheckedIconVisible(false);
        addChip.setEnsureMinTouchTargetSize(false);
        addChip.setOnClickListener(v -> promptNewCategory());
        binding.categories.addView(addChip);
    }

    private void promptNewCategory() {
        if (binding == null || ledgerViewModel == null) {
            return;
        }
        View form = getLayoutInflater().inflate(R.layout.dialog_category, null);
        EditText input = form.findViewById(R.id.categoryName);
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(currentType == Transaction.INCOME
                        ? R.string.new_income_category
                        : R.string.new_expense_category)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.add, null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Category created = ledgerViewModel.addCategory(currentType, input.getText().toString());
            if (created == null) {
                input.setError(getString(R.string.category_name_error));
                return;
            }
            catalog = ledgerViewModel.currentCategories();
            selectedKey = created.key;
            bindCategories(currentType, created.key);
            dialog.dismiss();
        }));
        dialog.show();
        input.requestFocus();
    }

    private void renderDate() {
        if (binding == null) {
            return;
        }
        if (selectedDate.getYear() == LocalDate.now().getYear()) {
            binding.dateLabel.setText(getString(R.string.month_day, selectedDate.getMonthValue(), selectedDate.getDayOfMonth()));
        } else {
            binding.dateLabel.setText(getString(
                    R.string.year_month_day,
                    selectedDate.getYear(),
                    selectedDate.getMonthValue(),
                    selectedDate.getDayOfMonth()
            ));
        }
    }

    private void pickDate() {
        DatePickerDialog dialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, day) -> {
                    selectedDate = LocalDate.of(year, month + 1, day);
                    renderDate();
                },
                selectedDate.getYear(),
                selectedDate.getMonthValue() - 1,
                selectedDate.getDayOfMonth()
        );
        dialog.show();
    }

    private void save() {
        if (binding == null) {
            return;
        }
        String evaluatedAmount = Money.evaluate(expression);
        long cents = evaluatedAmount == null ? -1L : Money.parseYuan(evaluatedAmount);
        if (cents < 0 || selectedKey == null) {
            binding.amountError.setVisibility(View.VISIBLE);
            return;
        }
        Bundle result = new Bundle();
        result.putString(EXTRA_ACTION, ACTION_SAVE);
        result.putLong(EXTRA_ID, id);
        result.putInt(EXTRA_TYPE, currentType);
        result.putLong(EXTRA_AMOUNT, cents);
        result.putString(EXTRA_CATEGORY, selectedKey);
        result.putString(EXTRA_NOTE, binding.note.getText().toString().trim());
        result.putLong(EXTRA_TIME, resolveTime());
        getParentFragmentManager().setFragmentResult(REQUEST, result);
        dismiss();
    }

    private long resolveTime() {
        ZoneId zone = ZoneId.systemDefault();
        if (originalAt > 0) {
            LocalDate originalDay = Instant.ofEpochMilli(originalAt).atZone(zone).toLocalDate();
            if (originalDay.equals(selectedDate)) {
                return originalAt;
            }
        }
        if (selectedDate.equals(LocalDate.now(zone))) {
            return System.currentTimeMillis();
        }
        return selectedDate.atTime(12, 0).atZone(zone).toInstant().toEpochMilli();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_entry)
                .setMessage(R.string.delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    Bundle result = new Bundle();
                    result.putString(EXTRA_ACTION, ACTION_DELETE);
                    result.putLong(EXTRA_ID, id);
                    getParentFragmentManager().setFragmentResult(REQUEST, result);
                    dismiss();
                })
                .show();
    }

}
