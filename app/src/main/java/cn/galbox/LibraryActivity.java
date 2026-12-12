package cn.galbox;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.text.Collator;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;

public class LibraryActivity extends Activity {
    private static final int INK = 0xff392f40,
            MUTED = 0xff705f70,
            ROSE = 0xff923f60,
            PAPER = 0xfffaf5f7,
            LIGHT = 0xfff3e4eb,
            WHITE = 0xffffffff;
    private static final int PICK_FOLDER = 7, ACCESS = 8, PICK_IMAGE = 9;
    private static final String[] SORTS = {"最近启动", "名称排序", "最近添加"};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Game> visible = new ArrayList<>();
    private LibraryStore store;
    private CoverLoader covers;
    private Game selected;
    private String query = "", pendingId, repairId;
    private int filter, sort;
    private ListView list;
    private TextView empty, count;
    private Button sortButton;
    private final List<Button> tabs = new ArrayList<>();
    private FolderScanner job;
    private AlertDialog progress;
    private boolean checking;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(PAPER);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(8192 | 16);
        covers = new CoverLoader(getContentResolver());
        try {
            store = new LibraryStore(getPreferences(0));
        } catch (JSONException e) {
            new AlertDialog.Builder(this)
                    .setTitle("游戏库暂时无法读取")
                    .setMessage("记录已保留，请重新打开应用。请勿清除应用数据。")
                    .setCancelable(false)
                    .setPositiveButton("关闭", (d, w) -> finish())
                    .show();
            return;
        }
        sort = getPreferences(0).getInt("sort", 0);
        if (state != null) {
            transferGame = state.getString("transferGame");
            exportName = state.getString("exportName");
            pendingId = state.getString("pending");
            repairId = state.getString("repair");
            query = state.getString("query", "");
            filter = state.getInt("filter");
            selected = store.find(state.getString("selected"));
        }
        if (selected == null) home();
        else details(selected);
        if (store.recovered) notice("已恢复上一次有效的游戏库，请核对最近的更改。");
        if (state != null && state.containsKey("scan")) scan(Uri.parse(state.getString("scan")));
    }

    private boolean reportActive;
    private static final int IMPORT_SAVE = 41, EXPORT_SAVE = 42;
    private String transferGame, exportName;


    @Override
    protected void onPause() {
        reportActive = false;
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reportActive = true;
        long attempt = getPreferences(0).getLong("attempt", 0);
        if (store == null || attempt <= 0 || getPreferences(0).getLong("backedUpAttempt", 0) == attempt) return;
        worker.execute(() -> {
            String failure = LaunchReport.read(this, attempt);
            if (failure == null) {
                backupAfterExit(attempt);
                return;
            }
            runOnUiThread(() -> {
                if (!alive() || isDestroyed() || !reportActive
                        || getPreferences(0).getLong("attempt", 0) != attempt) return;
                Game game = store.find(getPreferences(0).getString("attemptGame", ""));
                AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                        .setTitle(game == null ? "游戏运行异常" : "《" + game.title + "》运行异常")
                        .setMessage(failure)
                        .setNegativeButton("返回游戏库", null);
                if (game != null && !game.removed) {
                    if (LaunchReport.FILE.equals(failure))
                        dialog.setPositiveButton("重新定位", (d, w) -> pickFolder(game));
                    else dialog.setPositiveButton("重试", (d, w) -> launch(game));
                }
                dialog.show();
                getPreferences(0).edit().remove("attempt").remove("attemptGame").apply();
                LaunchReport.report(this, attempt).delete();
            });
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("transferGame", transferGame);
        state.putString("exportName", exportName);
        state.putString("pending", pendingId);
        state.putString("repair", repairId);
        state.putString("query", query);
        state.putInt("filter", filter);
        if (selected != null) state.putString("selected", selected.id);
        if (job != null) state.putString("scan", job.tree.toString());
    }

    @Override
    protected void onDestroy() {
        if (job != null) job.cancellation.cancel();
        if (progress != null) progress.dismiss();
        worker.shutdownNow();
        covers.close();
        super.onDestroy();
    }

    private int dp(int n) {
        return Math.round(getResources().getDisplayMetrics().density * n);
    }

    private void notice(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private boolean alive() {
        return !isDestroyed() && !isFinishing();
    }

    private LinearLayout box(boolean horizontal) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void pad(View view, int x, int y) {
        view.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    private LinearLayout.LayoutParams flex() {
        return new LinearLayout.LayoutParams(0, -2, 1);
    }

    private void surface(View view, int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        view.setBackground(bg);
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(text);
        return text;
    }

    private Button button(LinearLayout parent, String title, boolean primary, Runnable task) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(dp(48));
        pad(b, 10, 8);
        b.setTextColor(primary ? WHITE : ROSE);
        surface(b, primary ? ROSE : LIGHT, 14);
        b.setOnClickListener(v -> task.run());
        parent.addView(b);
        return b;
    }

    private void space(LinearLayout row, int n) {
        row.addView(new Space(this), dp(n), dp(n));
    }

    private boolean compact() {
        android.content.res.Configuration config = getResources().getConfiguration();
        return config.screenWidthDp < 360 || config.fontScale > 1.25f;
    }

    private void home() {
        selected = null;
        LinearLayout page = box(false);
        page.setBackgroundColor(PAPER);
        pad(page, 16, 10);
        LinearLayout header = box(true);
        page.addView(header);
        boolean landscape = getResources().getConfiguration().screenHeightDp < 410;
        ImageView art = new ImageView(this);
        art.setImageResource(R.drawable.hoshino);
        header.addView(art, dp(46), dp(60));
        space(header, 6);
        LinearLayout brand = box(false);
        header.addView(brand, flex());
        label(brand, "GalBox", 23, INK, true);
        count = label(brand, "", 13, MUTED, false);
        Button add = button(header, "＋ 添加游戏", true, () -> pickFolder(null));
        if (landscape) {
            header.removeView(add);
            header.setVisibility(View.GONE);
        }
        space(page, 8);
        LinearLayout tools = box(true);
        page.addView(tools);
        if (landscape) {
            tools.addView(add);
            space(tools, 8);
        }
        EditText search = new EditText(this);
        search.setSingleLine();
        search.setTextSize(16);
        search.setTextColor(INK);
        search.setHintTextColor(MUTED);
        search.setHint(compact() ? "搜索游戏" : "搜索游戏或文件夹");
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setText(query);
        search.setMinHeight(dp(48));
        pad(search, 12, 6);
        surface(search, WHITE, 12);
        tools.addView(search, flex());
        space(tools, 8);
        sortButton =
                button(
                        tools,
                        SORTS[sort] + " ▾",
                        false,
                        () ->
                                new AlertDialog.Builder(this)
                                        .setTitle("排序方式")
                                        .setSingleChoiceItems(
                                                SORTS,
                                                sort,
                                                (d, i) -> {
                                                    sort = i;
                                                    getPreferences(0)
                                                            .edit()
                                                            .putInt("sort", sort)
                                                            .apply();
                                                    sortButton.setText(SORTS[sort] + " ▾");
                                                    d.dismiss();
                                                    refresh();
                                                })
                                        .show());
        space(page, 8);
        LinearLayout filters = box(true);
        page.addView(filters);
        tabs.clear();
        for (String name : new String[] {"全部", "收藏", "最近", "已移除"}) {
            int index = tabs.size();
            if (index > 0) space(filters, 6);
            Button tab =
                    button(
                            filters,
                            name,
                            false,
                            () -> {
                                filter = index;
                                refresh();
                            });
            tab.setLayoutParams(flex());
            pad(tab, 2, 4);
            tabs.add(tab);
        }
        space(page, 10);
        empty = label(page, "", 16, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        pad(empty, 12, 18);
        empty.setLineSpacing(dp(5), 1);
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(10));
        list.setAdapter(new Cards());
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable text) {
                        query = text.toString();
                        refresh();
                    }
                });
        setContentView(page);
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        refresh();
    }

    private void refresh() {
        if (selected != null) return;
        visible.clear();
        String key = query.trim().toLowerCase(Locale.ROOT);
        int active = 0;
        for (Game game : store.games) {
            if (!game.removed) active++;
            if (game.removed != (filter == 3) || (filter == 1 && !game.favorite)) continue;
            if (filter == 2 && game.lastPlayed <= 0) continue;
            if ((game.title + " " + game.displayPath()).toLowerCase(Locale.ROOT).contains(key))
                visible.add(game);
        }
        Collections.reverse(visible);
        if (sort == 0) visible.sort(Comparator.comparingLong((Game g) -> g.lastPlayed).reversed());
        if (sort == 1)
            visible.sort(Comparator.comparing(g -> g.title, Collator.getInstance(Locale.CHINA)));
        for (int i = 0; i < tabs.size(); i++) {
            Button tab = tabs.get(i);
            tab.setSelected(i == filter);
            surface(tab, i == filter ? ROSE : LIGHT, 14);
            tab.setTextColor(i == filter ? WHITE : ROSE);
        }
        count.setText(compact() ? active + " 部游戏" : "游戏库 · " + active + " 部");
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        if (!key.isEmpty()) empty.setText("没找到匹配的作品，试试其他名称或清空搜索。");
        else if (filter == 1) empty.setText("还没有收藏。点游戏旁的「收藏」，就能在这里找到它。");
        else if (filter == 2) empty.setText("还没有启动记录。回到「全部」启动游戏后，就能在这里找到它。");
        else if (filter == 3) empty.setText("这里可以恢复移除的游戏记录。");
        else empty.setText("第一次添加游戏？\n点「＋ 添加游戏」，选择一部已解压的游戏，或选择装有多部游戏的文件夹。");
        ((Cards) list.getAdapter()).notifyDataSetChanged();
        list.setSelection(0);
    }

    private String lastTime(Game g) {
        if (g.lastPlayed == 0) return "尚未启动";
        return "上次启动  "
                + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(new Date(g.lastPlayed));
    }

    private final class Cards extends BaseAdapter {
        public int getCount() {
            return visible.size();
        }

        public Game getItem(int pos) {
            return visible.get(pos);
        }

        public long getItemId(int pos) {
            return pos;
        }

        public View getView(int pos, View reused, ViewGroup parent) {
            Card card = reused == null ? new Card() : (Card) reused.getTag();
            card.bind(getItem(pos));
            return card.row;
        }
    }

    private final class Card {
        final LinearLayout row = box(false),
                top = box(true),
                info = box(false),
                actions = box(true);
        final ImageView art = new ImageView(LibraryActivity.this);
        final TextView title = label(info, "", 19, INK, true),
                meta = label(info, "", 13, MUTED, false);
        final TextView initial = new TextView(LibraryActivity.this);
        final Button manage, favorite, start;
        Game item;

        Card() {
            row.setTag(this);
            surface(row, WHITE, 18);
            pad(row, 14, 14);
            row.addView(top);
            LinearLayout.LayoutParams imageSize = new LinearLayout.LayoutParams(dp(64), dp(80));
            imageSize.setMarginEnd(dp(14));
            initial.setTextSize(26);
            initial.setTextColor(INK);
            initial.setGravity(Gravity.CENTER);
            initial.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            top.addView(initial, imageSize);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            top.addView(art, imageSize);
            top.addView(info, flex());
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            top.setOnClickListener(v -> details(item));
            space(row, 12);
            row.addView(actions);
            manage = button(actions, "管理", false, () -> details(item));
            manage.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.35f));
            pad(manage, 2, 4);
            space(actions, 6);
            favorite =
                    button(
                            actions,
                            "收藏",
                            false,
                            () -> {
                                int position = list.getFirstVisiblePosition();
                                int offset = list.getChildAt(0).getTop();
                                item.favorite = !item.favorite;
                                store.save();
                                refresh();
                                list.setSelectionFromTop(position, offset);
                            });
            favorite.setLayoutParams(flex());
            space(actions, 6);
            start =
                    button(
                            actions,
                            "开始游戏",
                            true,
                            () -> {
                                if (item.removed) restore(item);
                                else if (item.entry.isEmpty()) pickFolder(item);
                                else launch(item);
                            });
            start.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.5f));
        }

        void bind(Game g) {
            item = g;
            title.setText(g.title);
            top.setContentDescription("管理《" + g.title + "》，" + g.engine + "，" + lastTime(g));
            meta.setText(g.engine + "  ·  " + (g.entry.isEmpty() ? "待重新定位" : lastTime(g)));
            favorite.setText(g.favorite ? (compact() ? "已选" : "已收藏") : "收藏");
            favorite.setVisibility(g.removed ? View.GONE : View.VISIBLE);
            String playLabel = compact() ? "启动" : "开始游戏";
            start.setText(g.removed ? "恢复" : g.entry.isEmpty() ? "定位" : playLabel);
            for (Button b : new Button[] {manage, favorite, start})
                b.setContentDescription(b.getText() + "，" + g.title);
            favorite.setContentDescription((g.favorite ? "取消收藏" : "收藏") + "，" + g.title);
            String cover = g.customCover.isEmpty() ? g.cover : g.customCover;
            art.setVisibility(cover.isEmpty() ? View.GONE : View.VISIBLE);
            if (!cover.isEmpty()) covers.load(art, cover, null);
            else art.setTag(null);
            initial.setVisibility(cover.isEmpty() ? View.VISIBLE : View.GONE);
            if (cover.isEmpty()) {
                String name = g.title.isEmpty() ? "?" : g.title;
                initial.setText(name.substring(0, name.offsetByCodePoints(0, 1)));
                int[] tints = {LIGHT, 0xffe9e4f6, 0xffe1efeb, 0xfff9eadb};
                surface(initial, tints[Math.floorMod(g.id.hashCode(), tints.length)], 12);
            }
        }
    }

    private void details(Game game) {
        selected = game;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAPER);
        LinearLayout page = box(false);
        pad(page, 20, 16);
        scroll.addView(page);
        button(page, "‹  返回游戏库", false, this::home);
        space(page, 16);
        ImageView art = new ImageView(this);
        page.addView(art, -1, dp(170));
        String cover = game.customCover.isEmpty() ? game.cover : game.customCover;
        covers.load(art, cover, () -> notice("封面暂时无法读取，请重新选择图片。"));
        label(page, game.title, 23, INK, true);
        label(page, game.engine + "  ·  " + lastTime(game), 14, MUTED, false);
        space(page, 12);
        TextView path =
                label(
                        page,
                        game.entry.isEmpty() ? "需要重新选择游戏文件夹" : game.displayPath(),
                        14,
                        MUTED,
                        false);
        path.setTextIsSelectable(true);
        space(page, 18);
        if (game.removed) {
            button(page, "恢复到游戏库", true, () -> restore(game));
        } else {
            if (!game.entry.isEmpty()) button(page, "开始游戏", true, () -> launch(game));
            space(page, 10);
            button(page, "存档管理 · 自动备份与迁移", false, () -> saves(game, null, false));
            space(page, 10);
            if (game.lastPlayed > 0) {
                button(page, "清除这款游戏的启动记录", false, () ->
                        new AlertDialog.Builder(this)
                                .setTitle("清除启动记录？")
                                .setMessage("《" + game.title + "》将从「最近」中消失。游戏、收藏和存档都会保留。")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("清除", (dialog, which) -> {
                                    game.lastPlayed = 0;
                                    store.save();
                                    home();
                                }).show());
                space(page, 10);
            }
            button(page, "修改游戏名称", false, () -> rename(game));
            space(page, 10);
            button(
                    page,
                    "更换封面",
                    false,
                    () -> {
                        pendingId = game.id;
                        startActivityForResult(
                                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType("image/*"),
                                PICK_IMAGE);
                    });
            if (!game.customCover.isEmpty()) {
                space(page, 10);
                button(page, "恢复默认封面", false, () -> changeCover(game, ""));
            }
            space(page, 10);
            button(page, "重新定位游戏文件夹", false, () -> pickFolder(game));
            space(page, 20);
            button(
                    page,
                    "从游戏库移除",
                    false,
                    () ->
                            new AlertDialog.Builder(this)
                                    .setTitle("移除《" + game.title + "》？")
                                    .setMessage("游戏文件和存档会保留，可在「已移除」中恢复记录。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton(
                                            "移除",
                                            (d, w) -> {
                                                game.removed = true;
                                                store.save();
                                                home();
                                                notice("已移除，可在「已移除」中恢复。");
                                            })
                                    .show());
        }
        setContentView(scroll);
    }

    private void restore(Game game) {
        game.removed = false;
        store.save();
        filter = 0;
        query = "";
        home();
        list.setSelection(visible.indexOf(game));
        notice("已恢复《" + game.title + "》");
    }

    private void rename(Game game) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(100)});
        input.setText(game.title);
        input.selectAll();
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("修改显示名称")
                        .setView(input)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("保存", null)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String name = input.getText().toString().trim();
                            if (name.isEmpty()) {
                                input.setError("请输入游戏名称");
                                return;
                            }
                            game.title = name;
                            query = "";
                            store.save();
                            dialog.dismiss();
                            details(game);
                        });
    }

    private void changeCover(Game game, String address) {
        String old = game.customCover;
        game.customCover = address;
        store.save();
        releaseUnused(old);
        details(game);
    }

    private void releaseUnused(String address) {
        if (address.isEmpty()) return;
        for (Game g : store.games) {
            if (address.equals(g.tree) || address.equals(g.customCover)) return;
        }
        try {
            getContentResolver()
                    .releasePersistableUriPermission(
                            Uri.parse(address), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // The system may have revoked the grant when the source was moved.
        }
    }

    private void pickFolder(Game target) {
        if (job != null) return;
        repairId = target == null ? null : target.id;
        Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (target != null)
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(target.tree));
        startActivityForResult(intent, PICK_FOLDER);
    }

    @Override
    protected void onActivityResult(int request, int status, Intent data) {
        super.onActivityResult(request, status, data);
        if (status != RESULT_OK || data == null || data.getData() == null) return;
        Uri source = data.getData();
        if (request == IMPORT_SAVE || request == EXPORT_SAVE) {
            Game game = store.find(transferGame);
            if (game != null && !game.removed) transfer(game, source, request == EXPORT_SAVE ? exportName : null);
            return;
        }
        if (request == PICK_FOLDER) {
            if (!"com.android.externalstorage.documents".equals(source.getAuthority())
                    || !DocumentsContract.isTreeUri(source)
                    || !DocumentsContract.getTreeDocumentId(source).startsWith("primary:")) {
                retry("请在文件选择器左侧选择「手机内部存储」，再打开已解压的游戏目录。当前引擎需要本地路径。");
                return;
            }
            scan(source);
        } else if (request == PICK_IMAGE) {
            Game target = store.find(pendingId);
            if (target != null && persist(source)) changeCover(target, source.toString());
        }
    }

    private boolean persist(Uri source) {
        try {
            getContentResolver()
                    .takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (SecurityException e) {
            notice("无法保留访问权限，请从系统文件管理器重新选择。");
            return false;
        }
    }

    private void retry(String reason) {
        new AlertDialog.Builder(this)
                .setTitle("未添加游戏")
                .setMessage(reason)
                .setNegativeButton("返回", null)
                .setPositiveButton("重新选择", (d, w) -> pickFolder(store.find(repairId)))
                .show();
    }

    private void scan(Uri tree) {
        FolderScanner task = new FolderScanner(getContentResolver(), tree);
        job = task;
        progress =
                new AlertDialog.Builder(this)
                        .setTitle("扫描游戏目录")
                        .setMessage("正在查找游戏入口…")
                        .setNegativeButton("取消扫描", (d, w) -> d.cancel())
                        .setOnCancelListener(
                                d -> {
                                    task.cancellation.cancel();
                                    job = null;
                                })
                        .show();
        progress.setCanceledOnTouchOutside(false);
        worker.execute(
                () -> {
                    try {
                        task.scan(
                                (folders, found) ->
                                        runOnUiThread(
                                                () -> {
                                                    if (alive() && job == task)
                                                        progress.setMessage(
                                                                "已检查 "
                                                                        + folders
                                                                        + " 个文件夹，发现 "
                                                                        + found
                                                                        + " 个候选入口");
                                                }));
                    } catch (OperationCanceledException cancelled) {
                        return;
                    } catch (RuntimeException problem) {
                        runOnUiThread(
                                () -> {
                                    if (!alive() || job != task) return;
                                    progress.dismiss();
                                    job = null;
                                    retry("无法完整读取目录，请检查文件访问权限后重新选择。");
                                });
                        return;
                    }
                    runOnUiThread(
                            () -> {
                                if (!alive() || job != task) return;
                                progress.dismiss();
                                preview(task);
                            });
                });
    }

    private void preview(FolderScanner task) {
        Game target = store.find(repairId);
        ImportPlan plan = new ImportPlan(store, task, target);
        if (plan.choices.isEmpty()) {
            job = null;
            if (plan.onlyDuplicates) notice("发现的作品都在游戏库中。");
            else retry(plan.notes + "\n请选择含 data.xp3 的完整目录。压缩包请先解压，重新定位时请避开其他已入库的作品。");
            return;
        }
        boolean[] checked = plan.checked;
        String[] names = plan.labels;
        String title = target == null ? "选择要添加的游戏" : "为《" + target.title + "》选择新入口";
        LinearLayout heading = box(false);
        pad(heading, 20, 14);
        label(heading, title, 19, INK, true);
        if (!plan.notes.isEmpty()) label(heading, plan.notes, 14, MUTED, false);
        AlertDialog.Builder builder =
                new AlertDialog.Builder(this)
                        .setCustomTitle(heading)
                        .setNegativeButton("取消", null)
                        .setPositiveButton(target == null ? "加入游戏库" : "确认定位", null);
        if (target == null) {
            builder.setMultiChoiceItems(names, checked, (d, i, on) -> checked[i] = on);
        } else {
            Arrays.fill(checked, false);
            builder.setSingleChoiceItems(
                    names,
                    -1,
                    (d, i) -> {
                        Arrays.fill(checked, false);
                        checked[i] = true;
                    });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(
                d -> {
                    if (job == task) job = null;
                });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            List<Game> picked;
                            try {
                                picked = plan.selection();
                            } catch (IllegalArgumentException invalid) {
                                notice(invalid.getMessage());
                                return;
                            }
                            if (!persist(task.tree)) return;
                            for (String address : plan.apply(store, picked)) releaseUnused(address);
                            dialog.dismiss();
                            job = null;
                            repairId = null;
                            query = "";
                            filter = 0;
                            home();
                            notice(
                                    target == null
                                            ? "已加入 " + picked.size() + " 部游戏"
                                            : "已更新位置，保留了原来的名称和收藏。");
                        });
    }

    private void backupAfterExit(long attempt) {
        File marker = new File(getFilesDir(), "clean-" + attempt);
        for (int i = 0; i < 8 && !marker.exists(); i++) SystemClock.sleep(100);
        if (!marker.exists()) {
            if (LaunchReport.read(this, attempt) != null || !marker.exists()) return;
        }
        String id = getPreferences(0).getString("attemptGame", "");
        if (getPreferences(0).getLong("attempt", 0) != attempt) return;
        for (int i = 0; i < 12; i++) {
            try (SaveGuard guard = new SaveGuard(getFilesDir())) {
                if (!marker.exists() || getPreferences(0).getLong("attempt", 0) != attempt) return;
                if (getPreferences(0).getBoolean("auto-" + id, true)) {
                    File entry = GameFiles.resolve(Uri.parse(getPreferences(0).getString("attemptEntry", "")));
                    if (entry == null) throw new IOException("游戏目录不可读");
                    new SaveVault(entry.getParentFile(), new File(getFilesDir(), "saves"), id).afterExit();
                }
                if (getPreferences(0).getLong("attempt", 0) == attempt) {
                    getPreferences(0).edit().putLong("backedUpAttempt", attempt).apply();
                }
                marker.delete();
                return;
            } catch (IOException | RuntimeException error) {
                if (error instanceof SaveGuard.Busy && i < 11) { SystemClock.sleep(100); continue; }
                runOnUiThread(() -> { if (alive()) notice("自动备份未完成，请在管理中检查空间和目录权限。"); });
                return;
            }
        }
    }

    private void chooseExport(Game game, File item, AlertDialog dialog) {
        transferGame = game.id;
        exportName = item == null ? "current" : item.getName();
        String stamp = item == null ? String.valueOf(System.currentTimeMillis()) : exportName.split("-")[0];
        dialog.dismiss();
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, "GalBox-" + stamp + ".gbsave"), EXPORT_SAVE);
    }

    private void removeBackup(Game game, SaveVault vault, File item, AlertDialog dialog) {
        new AlertDialog.Builder(this).setTitle("删除这份备份？")
                .setMessage("《" + game.title + "》\n" + snapshotName(item)
                        + "\n\n删除后无法撤销。当前游戏进度、其他备份和已导出的文件都会保留。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认删除", (d, w) -> {
                    dialog.dismiss();
                    worker.execute(() -> {
                        try (SaveGuard guard = new SaveGuard(getFilesDir())) {
                            vault.deleteBackup(item);
                        } catch (IOException | RuntimeException e) {
                            runOnUiThread(() -> { if (alive()) notice("删除未完成：" + e.getMessage()); });
                        }
                        runOnUiThread(() -> { if (alive()) saves(game, null, false); });
                    });
                }).show();
    }

    private void transfer(Game game, Uri uri, String name) {
        AlertDialog busy = new AlertDialog.Builder(this).setMessage(name == null ? "正在校验导入文件…" : "正在导出…")
                .setCancelable(false).show();
        worker.execute(() -> {
            try (SaveGuard guard = new SaveGuard(getFilesDir())) {
                File entry = GameFiles.resolve(Uri.parse(game.entry));
                if (entry == null) throw new IOException("请重新定位游戏目录");
                SaveVault vault = new SaveVault(entry.getParentFile(), new File(getFilesDir(), "saves"), game.id);
                if (name == null) {
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException("文件不可读");
                        new SaveTransfer().importFrom(entry, vault, in);
                    }
                } else {
                    File item = new File(vault.root, name);
                    if (!"current".equals(name) && !Arrays.asList(vault.list()).contains(item)) throw new IOException("备份已不存在");
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException("无法写入目标位置");
                        if ("current".equals(name)) vault.exportCurrent(entry, out);
                        else new SaveTransfer().exportTo(entry, item, out);
                    }
                }
                runOnUiThread(() -> {
                    busy.dismiss();
                    if (!alive()) return;
                    notice(name == null ? "已导入备份，选择它并确认恢复后生效。" : "备份已导出");
                    saves(game, null, false);
                });
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    busy.dismiss();
                    if (alive()) new AlertDialog.Builder(this).setTitle("存档传输未完成")
                            .setMessage(error.getMessage() == null ? "请检查文件完整性及读写权限。" : error.getMessage())
                            .setPositiveButton("关闭", null).show();
                });
            }
        });
    }

    private String snapshotName(File item) {
        String[] parts = item.getName().split("-");
        String kind = "A".equals(parts[1]) ? "恢复前保护" : "C".equals(parts[1]) ? "退出自动备份"
                : "I".equals(parts[1]) ? "导入备份" : "手动备份";
        return kind + "  ·  "
                + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
                        .format(new Date(Long.parseLong(parts[0])));
    }

    private void saves(Game game, File restore, boolean create) {
        AlertDialog busy = new AlertDialog.Builder(this)
                .setMessage(restore != null ? "正在校验并恢复，请勿关闭应用…" :
                        create ? "正在复制并校验存档…" : "正在检查存档…")
                .setCancelable(false).show();
        worker.execute(() -> {
            try {
                File entry = GameFiles.resolve(Uri.parse(game.entry));
                if (entry == null) throw new IOException("请先检查存储权限，并在管理页重新定位游戏目录。");
                SaveVault vault = new SaveVault(entry.getParentFile(), new File(getFilesDir(), "saves"), game.id);
                File[] items;
                boolean found;
                try (SaveGuard guard = new SaveGuard(getFilesDir())) {
                    if (create) vault.backup(false);
                    if (restore != null) vault.restore(restore);
                    items = vault.list();
                    File[] files = vault.live.listFiles();
                    found = files != null && files.length > 0;
                }
                runOnUiThread(() -> {
                    busy.dismiss();
                    if (!alive()) return;
                    String result = create ? "备份已校验并保存。\n" : restore != null ? "已恢复。请进入游戏读取存档。\n" : "";
                    LinearLayout panel = box(false);
                    pad(panel, 20, 12);
                    label(panel, result + (found ? "已找到 savedata 文件夹。请先在游戏内保存并退出。" :
                            "尚未找到存档。请先在游戏中保存并退出，或从下方备份恢复。")
                            + "\n本机备份随卸载或清除数据丢失，换机前请导出。", 14, MUTED, false);
                    space(panel, 10);
                    AlertDialog dialog = new AlertDialog.Builder(this).setTitle("《" + game.title + "》存档")
                            .setNegativeButton("关闭", null).create();
                    CheckBox auto = new CheckBox(this);
                    auto.setText("退出游戏后自动备份（仅保留最近 3 份）");
                    auto.setTextColor(INK);
                    auto.setChecked(getPreferences(0).getBoolean("auto-" + game.id, true));
                    auto.setOnCheckedChangeListener((v, checked) ->
                            getPreferences(0).edit().putBoolean("auto-" + game.id, checked).apply());
                    panel.addView(auto);
                    label(panel, "内容未变化时跳过。手动备份和恢复前保护副本不参与轮换。", 13, MUTED, false);
                    space(panel, 10);
                    button(panel, "备份当前存档", true, () -> {
                        dialog.dismiss();
                        saves(game, null, true);
                    }).setEnabled(found);
                    space(panel, 8);
                    LinearLayout transfers = box(true);
                    panel.addView(transfers);
                    Button load = button(transfers, "导入外部存档", false, () -> {
                        transferGame = game.id;
                        dialog.dismiss();
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT_SAVE);
                    });
                    load.setLayoutParams(flex());
                    space(transfers, 8);
                    Button send = button(transfers, "导出当前存档", false, () -> chooseExport(game, null, dialog));
                    send.setLayoutParams(flex());
                    pad(load, 2, 4);
                    pad(send, 2, 4);
                    send.setEnabled(found);
                    space(panel, 8);
                    label(panel, "备份和导出包含 savedata 目录中已保存的全部存档槽及相关数据，不包含尚未保存的游戏进度。\n导出为 .gbsave 文件。导入后，请在历史备份中选择恢复。", 13, MUTED, false);
                    space(panel, 16);
                    label(panel, "历史备份 · " + items.length + " 份", 15, INK, true);
                    for (File item : items) {
                        space(panel, 12);
                        label(panel, snapshotName(item), 14, INK, false);
                        space(panel, 6);
                        LinearLayout actions = box(true);
                        panel.addView(actions);
                        Button recover = button(actions, "恢复", false, () ->
                                new AlertDialog.Builder(this).setTitle("恢复《" + game.title + "》？")
                                        .setMessage(snapshotName(item) + "\n\n将替换以下目录中的全部进度和设置，现有非空存档会先自动备份。\n\n"
                                                + game.folder() + "/savedata")
                                        .setNegativeButton("取消", null)
                                        .setPositiveButton("确认恢复", (d, w) -> {
                                            dialog.dismiss();
                                            saves(game, item, false);
                                        }).show());
                        space(actions, 6);
                        Button export = button(actions, "导出", false, () -> chooseExport(game, item, dialog));
                        space(actions, 6);
                        Button delete = button(actions, "删除", false, () -> removeBackup(game, vault, item, dialog));
                        for (Button action : new Button[] {recover, export, delete}) {
                            action.setLayoutParams(flex());
                            pad(action, 2, 4);
                            action.setContentDescription(action.getText() + "，" + snapshotName(item));
                        }
                    }
                    ScrollView scroll = new ScrollView(this);
                    scroll.addView(panel);
                    dialog.setView(scroll);
                    dialog.show();
                });
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    busy.dismiss();
                    if (alive()) new AlertDialog.Builder(this).setTitle("存档操作未完成")
                            .setMessage("请检查可用空间和目录读写权限。\n" + error.getMessage())
                            .setPositiveButton("知道了", null).show();
                });
            }
        });
    }

    private void launch(Game game) {
        if (checking) return;
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingId = game.id;
            requestPermissions(
                    new String[] {
                        android.Manifest.permission.READ_EXTERNAL_STORAGE,
                        android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    },
                    ACCESS);
            return;
        }
        checking = true;
        Uri entry = Uri.parse(game.entry);
        worker.execute(
                () -> {
                    boolean readable = GameFiles.resolve(entry) != null;
                    runOnUiThread(
                            () -> {
                                checking = false;
                                if (!alive() || game.removed) return;
                                if (!readable) {
                                    new AlertDialog.Builder(this)
                                            .setTitle("找不到《" + game.title + "》的启动文件")
                                            .setMessage(
                                                    "文件可能已移动或无法读取。重新选择游戏目录即可保留名称和收藏。\n"
                                                            + game.displayPath())
                                            .setPositiveButton("重新定位", (d, w) -> pickFolder(game))
                                            .setNegativeButton("返回", null)
                                            .show();
                                    return;
                                }
                                try {
                                    long attempt = System.currentTimeMillis();
                                    startActivity(
                                            new Intent(this, GameActivity.class)
                                                    .putExtra("attempt", attempt)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    .putExtra("entry", entry));
                                    long previous = getPreferences(0).getLong("attempt", 0);
                                    LaunchReport.report(this, previous).delete();
                                    new File(getFilesDir(), "clean-" + previous).delete();
                                    getPreferences(0).edit().putLong("attempt", attempt)
                                            .putString("attemptGame", game.id).putString("attemptEntry", game.entry).apply();
                                    game.lastPlayed = attempt;
                                    store.save();
                                    if (selected != null) home();
                                    else refresh();
                                } catch (ActivityNotFoundException | SecurityException e) {
                                    notice("无法打开内置引擎，请检查权限或重新安装完整应用。");
                                }
                            });
                });
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != ACCESS) return;
        Game game = store.find(pendingId);
        pendingId = null;
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this)
                    .setTitle("允许访问游戏目录")
                    .setMessage("内置引擎需要读取同目录资源并保存游戏进度。授权后请再次点「开始游戏」。")
                    .setPositiveButton(
                            "打开设置",
                            (d, w) ->
                                    startActivity(
                                            new Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("取消", null)
                    .show();
        } else if (game != null) launch(game);
    }

    @Override
    public void onBackPressed() {
        if (selected != null) home();
        else if (!query.isEmpty() || filter != 0) {
            query = "";
            filter = 0;
            home();
        } else super.onBackPressed();
    }
}
