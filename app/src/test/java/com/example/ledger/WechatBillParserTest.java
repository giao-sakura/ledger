package com.example.ledger;

import static org.junit.Assert.assertEquals;

import com.example.ledger.data.Category;
import com.example.ledger.data.Transaction;
import com.example.ledger.ui.WechatBillParser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class WechatBillParserTest {
    private final List<Category> categories = Arrays.asList(
            new Category("transit", "交通", Transaction.EXPENSE, 0, "行", false),
            new Category("fun", "娱乐", Transaction.EXPENSE, 0, "娱", false),
            new Category("shopping", "购物", Transaction.EXPENSE, 0, "购", false),
            new Category("other", "其他", Transaction.EXPENSE, 0, "其", false),
            new Category("salary", "工资", Transaction.INCOME, 0, "薪", false),
            new Category("other_income", "其他", Transaction.INCOME, 0, "其", false)
    );

    @Test
    public void readsOneDayOfWechatRowsWithoutKeepingTheClock() {
        List<WechatBillParser.Piece> pieces = new ArrayList<>();
        pieces.add(piece("2026年12月", 120, 40));
        pieces.add(piece("总支出¥1480.43 总入账¥400.63", 180, 80));
        pieces.add(piece("交通", 70, 160));
        pieces.add(piece("-0.99", 360, 176));
        pieces.add(piece("19:00 | 杭州青奇", 150, 196));
        pieces.add(piece("交通", 70, 280));
        pieces.add(piece("-0.99", 360, 296));
        pieces.add(piece("18:04 | 杭州青奇", 150, 316));
        pieces.add(piece("娱乐", 70, 400));
        pieces.add(piece("-8.00", 360, 416));
        pieces.add(piece("17:58 | QQ音乐会员", 160, 436));
        pieces.add(piece("记一笔", 300, 560));
        pieces.add(piece("明细", 40, 640));

        List<WechatBillParser.Bill> bills = WechatBillParser.parse(pieces, categories);

        assertEquals(3, bills.size());
        assertEquals(Transaction.EXPENSE, bills.get(0).type);
        assertEquals(99L, bills.get(0).amountCents);
        assertEquals("transit", bills.get(0).categoryKey);
        assertEquals("杭州青奇", bills.get(0).note);
        assertEquals("杭州青奇", bills.get(1).note);
        assertEquals("fun", bills.get(2).categoryKey);
        assertEquals("QQ音乐会员", bills.get(2).note);
    }

    @Test
    public void dropsClockAndBarWhenOcrGluesThemToTheMerchant() {
        List<WechatBillParser.Piece> pieces = new ArrayList<>();
        pieces.add(piece("娱乐", 70, 100));
        pieces.add(piece("-8.00", 360, 116));
        pieces.add(piece("17:581QQ音乐会员", 160, 136));
        pieces.add(piece("其他", 70, 220));
        pieces.add(piece("-13.80", 360, 236));
        pieces.add(piece("11:381朱记大碗面荣盛山湖槌店", 180, 256));
        pieces.add(piece("交通", 70, 340));
        pieces.add(piece("-0.99", 360, 356));
        pieces.add(piece("08:091杭州青奇", 150, 376));
        pieces.add(piece("交通", 70, 460));
        pieces.add(piece("-0.99", 360, 476));
        pieces.add(piece("1杭州青奇", 150, 496));

        List<WechatBillParser.Bill> bills = WechatBillParser.parse(pieces, categories);

        assertEquals(4, bills.size());
        assertEquals("QQ音乐会员", bills.get(0).note);
        assertEquals("朱记大碗面荣盛山湖槌店", bills.get(1).note);
        assertEquals("杭州青奇", bills.get(2).note);
        assertEquals("杭州青奇", bills.get(3).note);
    }

    @Test
    public void treatsAnUnsignedExpenseCategoryAsExpenseAndLeavesIncomePositive() {
        List<WechatBillParser.Piece> pieces = new ArrayList<>();
        pieces.add(piece("购物", 70, 100));
        pieces.add(piece("12:01 | 邻客便利店", 160, 128));
        pieces.add(piece("9.00", 360, 112));
        pieces.add(piece("工资", 70, 240));
        pieces.add(piece("+400.63", 360, 256));

        List<WechatBillParser.Bill> bills = WechatBillParser.parse(pieces, categories);

        assertEquals(2, bills.size());
        assertEquals(Transaction.EXPENSE, bills.get(0).type);
        assertEquals("shopping", bills.get(0).categoryKey);
        assertEquals("邻客便利店", bills.get(0).note);
        assertEquals(900L, bills.get(0).amountCents);
        assertEquals(Transaction.INCOME, bills.get(1).type);
        assertEquals("salary", bills.get(1).categoryKey);
        assertEquals(40063L, bills.get(1).amountCents);
        assertEquals("", bills.get(1).note);
    }

    @Test
    public void unknownCategoryFallsBackToOther() {
        List<WechatBillParser.Piece> pieces = new ArrayList<>();
        pieces.add(piece("人情", 70, 100));
        pieces.add(piece("-20.00", 360, 112));
        pieces.add(piece("随礼", 150, 128));

        List<WechatBillParser.Bill> bills = WechatBillParser.parse(pieces, categories);

        assertEquals(1, bills.size());
        assertEquals("other", bills.get(0).categoryKey);
        assertEquals("人情 随礼", bills.get(0).note);
    }

    private static WechatBillParser.Piece piece(String text, int x, int y) {
        return new WechatBillParser.Piece(text, x, y, 24);
    }
}
