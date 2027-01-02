package com.pavdew.pyscript;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.animation.DecelerateInterpolator;
import java.util.regex.*;
import android.view.inputmethod.InputMethodManager;
import android.view.*;
import android.widget.*;
import com.chaquo.python.*;
import java.io.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private EditText code;
    private TextView console;
    private ScrollView scroll;
    private volatile boolean busy;
    private final LinkedBlockingQueue<String> answers = new LinkedBlockingQueue<>();

    private static final int BG = 0xFF232326, PANEL = 0xFF2E2E32, DARK = 0xFF18181A, YELLOW = 0xFFFFD43B;
    private static final String BUILT_IN = "numpy pandas matplotlib pillow lxml cryptography requests beautifulsoup4 pyTelegramBotAPI telethon flask openpyxl yt-dlp qrcode colorama rich tqdm python-dotenv schedule";
    private static final String EXTRA = "httpx pypdf python-docx fastapi discord.py python-telegram-bot pytz python-dateutil pyyaml click jinja2 tabulate feedparser wikipedia gtts pyfiglet emoji faker pyjwt websockets paho-mqtt peewee sqlalchemy xlsxwriter markdown sympy mpmath networkx";

    private LinearLayout output, library, drawer;
    private View shade, home;
    private EditText search;
    private final java.util.ArrayList<String> rows = new java.util.ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        home = root;
        root.setFocusableInTouchMode(true);

        LinearLayout editor = screen(BG);
        editor.addView(header("☰", v -> drawer(true), "Python Script", "⋮", v -> {
            PopupMenu menu = new PopupMenu(this, v);
            menu.getMenu().add(0, android.R.id.undo, 0, "↶   Назад");
            menu.getMenu().add(0, android.R.id.redo, 1, "↷   Вперед");
            menu.setOnMenuItemClickListener(item -> code.onTextContextMenuItem(item.getItemId()));
            menu.show();
        }));
        code = new CodeEditor(this);
        code.setTypeface(Typeface.MONOSPACE);
        code.setTextSize(14);
        code.setTextColor(Color.WHITE);
        code.setBackgroundColor(BG);
        code.setGravity(Gravity.TOP);
        code.setPadding(code.getPaddingLeft(), 24, 24, 240);
        code.setHorizontallyScrolling(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setText(getPreferences(0).getString("code", "name = input(\"Как тебя зовут? \")\nprint(f\"Привет, {name}!\")\n"));
        code.setHighlightColor(0x66FFD43B);
        final Runnable paint = this::highlight;
        code.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { code.removeCallbacks(paint); code.postDelayed(paint, 150); }
        });
        code.addTextChangedListener(new Pairs());
        highlight();
        editor.addView(code, new LinearLayout.LayoutParams(-1, 0, 1));
        // автоотступ после Enter
        code.setFilters(new InputFilter[] { (source, start, end, dest, dstart, dend) -> {
            if (end - start != 1 || source.charAt(start) != '\n') return null;
            String before = dest.subSequence(0, dstart).toString();
            return "\n" + spaces(indentAfter(before.substring(before.lastIndexOf('\n') + 1)));
        } });

        // панель символов: листается вбок
        LinearLayout keys = new LinearLayout(this);
        keys.addView(key_("Tab", v -> tab()));
        for (String symbol : ": ; ' \" # ( ) [ ] { } < > = - + * / ^ % $ | ! ? _".split(" "))
            keys.addView(key_(symbol, v -> insert(symbol)));
        keys.addView(key_("⇤", v -> unindent()));
        HorizontalScrollView bar = new HorizontalScrollView(this);
        bar.setBackgroundColor(PANEL);
        bar.addView(keys);
        editor.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(editor);

        float dp = getResources().getDisplayMetrics().density;
        ImageView play = new ImageView(this);
        play.setImageResource(R.drawable.play);
        play.setPadding((int) (12 * dp), (int) (12 * dp), (int) (12 * dp), (int) (12 * dp));
        play.setOnClickListener(v -> {
            if (!busy) task("run", code.getText().toString());
            show(output);
        });
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(YELLOW);
        play.setBackground(circle);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams((int) (52 * dp), (int) (52 * dp), Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, (int) (20 * dp), (int) (68 * dp));
        press(play);
        root.addView(play, corner);

        output = screen(DARK);
        output.addView(header("←", v -> hide(output), "Выполнение", "■", v -> {
            answers.offer("");
            module().callAttr("stop");
        }));
        console = new TextView(this);
        console.setTypeface(Typeface.MONOSPACE);
        console.setTextColor(Color.WHITE);
        console.setTextIsSelectable(true);
        console.setPadding(24, 16, 24, 16);
        scroll = new ScrollView(this);
        scroll.addView(console);
        output.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(output);

        library = screen(BG);
        library.setVisibility(View.GONE);
        library.addView(header("←", v -> hide(library), "Библиотека", "", null));
        search = new EditText(this);
        search.setHint("Поиск модуля");
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.GRAY);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        library.addView(search);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, rows);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        android.view.animation.Animation fade = new android.view.animation.AlphaAnimation(0, 1);
        fade.setDuration(220);
        list.setLayoutAnimation(new android.view.animation.LayoutAnimationController(fade, 0.12f));
        list.setOnItemClickListener((parent, view, position, id) -> {
            String row = rows.get(position);
            if (row.startsWith("✓")) { Toast.makeText(this, "Уже установлен", Toast.LENGTH_SHORT).show(); return; }
            if (busy) { Toast.makeText(this, "Сначала остановите скрипт", Toast.LENGTH_SHORT).show(); return; }
            task("install", row.substring(2));
            show(output);
        });
        library.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(library);

        shade = new View(this);
        shade.setBackgroundColor(0x99000000);
        shade.setVisibility(View.GONE);
        shade.setOnClickListener(v -> drawer(false));
        root.addView(shade);

        int width = (int) (260 * getResources().getDisplayMetrics().density);
        drawer = column();
        drawer.setBackgroundColor(PANEL);
        drawer.setClickable(true);
        drawer.setTranslationX(-width);
        menu("Библиотека", () -> { search.setText(""); filter(); show(library); list.scheduleLayoutAnimation(); });
        menu("Открыть файл", () -> pick(Intent.ACTION_OPEN_DOCUMENT, 1));
        menu("Сохранить файл", () -> pick(Intent.ACTION_CREATE_DOCUMENT, 2));
        // версия Python в самом низу меню
        drawer.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        TextView version = new TextView(this);
        version.setText("Python " + Python.getInstance().getModule("platform").callAttr("python_version").toString());
        version.setTextSize(14);
        version.setTextColor(Color.GRAY);
        version.setPadding(48, 32, 48, 48);
        drawer.addView(version);
        root.addView(drawer, new FrameLayout.LayoutParams(width, -1));
        setContentView(root);
        if (state == null) root.addView(new Splash(this, () -> askNotifications()), new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView key_(String text, View.OnClickListener action) {
        float dp = getResources().getDisplayMetrics().density;
        TextView view = icon(text, Color.WHITE, action);
        view.setTextSize(18);
        view.setLayoutParams(new LinearLayout.LayoutParams((int) (60 * dp), (int) (48 * dp)));
        return view;
    }

    private static String spaces(int count) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < count; i++) result.append(' ');
        return result.toString();
    }

    // сколько пробелов нужно на строке, следующей за line
    private static int indentAfter(String line) {
        int indent = 0;
        while (indent < line.length() && line.charAt(indent) == ' ') indent++;
        String text = line.replaceAll("\"[^\"]*\"|'[^']*'", "\"\"").replaceAll("#.*", "").trim();
        if (text.endsWith(":") || text.endsWith("(") || text.endsWith("[") || text.endsWith("{")) return indent + 4;
        if (text.matches("(return|pass|break|continue|raise)\\b.*")) return Math.max(0, indent - 4);
        return indent;
    }

    private void insert(String symbol) {
        int a = Math.max(0, code.getSelectionStart()), b = Math.max(0, code.getSelectionEnd());
        code.getText().replace(Math.min(a, b), Math.max(a, b), symbol);
    }

    private void tab() {
        Editable text = code.getText();
        int from = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int to = Math.max(from, Math.max(code.getSelectionStart(), code.getSelectionEnd()));
        String all = text.toString();
        int line = all.lastIndexOf('\n', from - 1) + 1;
        if (from != to) { // выделено: сдвигаем все выделенные строки
            for (int i = all.lastIndexOf('\n', to - 2); i >= line; i = all.lastIndexOf('\n', i - 1)) {
                text.insert(i + 1, "    ");
                if (i == 0) break;
            }
            text.insert(line, "    ");
            return;
        }
        String left = all.substring(line, from);
        int count = 4 - left.length() % 4;
        if (line > 0 && left.trim().isEmpty()) { // в начале строки: сразу до нужного уровня
            int previous = all.lastIndexOf('\n', line - 2) + 1;
            int need = indentAfter(all.substring(previous, line - 1));
            if (need > left.length()) count = need - left.length();
        }
        text.insert(from, spaces(count));
    }

    private void unindent() {
        Editable text = code.getText();
        int cursor = Math.max(0, code.getSelectionStart());
        int line = text.toString().lastIndexOf('\n', cursor - 1) + 1;
        int count = 0;
        while (count < 4 && line + count < text.length() && text.charAt(line + count) == ' ') count++;
        text.delete(line, line + count);
    }

    // без этого многие телефоны замораживают приложение в фоне
    private void askBattery() {
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (power.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                android.net.Uri.parse("package:" + getPackageName())));
        } catch (Exception e) { Toast.makeText(this, "Отключите экономию батареи в настройках", Toast.LENGTH_LONG).show(); }
    }

    private void askNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 3);
    }

    // заставка: глаз смотрит вправо, влево, моргает и впускает в приложение
    private static class Splash extends View {
        private static final int DURATION = 1500;
        private final Paint yellow = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path eye = new Path();
        private final Runnable finished;
        private float time;
        private boolean started;

        Splash(android.content.Context context, Runnable finished) {
            super(context);
            this.finished = finished;
            setClickable(true);
            yellow.setColor(YELLOW);
            dark.setColor(0xFF121212);
            eye.moveTo(-200, 0);
            eye.quadTo(0, -224, 200, 0);
            eye.quadTo(0, 224, -200, 0);
            eye.close();
        }

        // плавный переход от 0 до 1 между моментами from и to
        private float step(float from, float to) {
            float x = Math.max(0, Math.min(1, (time - from) / (to - from)));
            return x * x * (3 - 2 * x);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (started) return;
            started = true;
            android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0, DURATION);
            animator.setDuration(DURATION);
            animator.setInterpolator(new android.view.animation.LinearInterpolator());
            animator.addUpdateListener(a -> {
                time = (float) a.getAnimatedValue();
                setAlpha(1 - step(1200, DURATION));
                invalidate();
            });
            animator.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    post(() -> {
                        ViewGroup parent = (ViewGroup) getParent();
                        if (parent != null) parent.removeView(Splash.this);
                        finished.run();
                    });
                }
            });
            animator.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF121212);
            float look = 58 * (step(150, 330) - 2 * step(450, 700) + step(800, 950));
            float open = 1 - 0.95f * (step(960, 1050) - step(1050, 1160));
            float size = Math.min(getWidth(), getHeight()) * 0.6f / 400 * (0.85f + 0.15f * step(0, 200) + 2.5f * step(1180, DURATION));
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(size, size * open);
            canvas.drawPath(eye, yellow);
            canvas.clipPath(eye);
            canvas.translate(look, 0);
            canvas.drawRoundRect(-18, -86, 18, 86, 15, 15, dark);
            canvas.drawRoundRect(-48, -98, 48, -68, 15, 15, dark);
            canvas.drawRoundRect(-48, 68, 48, 98, 15, 15, dark);
        }
    }

    // автозакрытие скобок и кавычек
    private static class Pairs implements TextWatcher {
        private static final String OPEN = "([{\"'", CLOSE = ")]}\"'";
        private String removed = "";
        private int start, count;
        private boolean editing;

        public void beforeTextChanged(CharSequence s, int from, int before, int after) {
            if (!editing) removed = s.subSequence(from, from + before).toString();
        }

        public void onTextChanged(CharSequence s, int from, int before, int after) {
            if (!editing) { start = from; count = after; }
        }

        public void afterTextChanged(Editable text) {
            if (editing) return;
            editing = true;
            if (count == 1) typed(text);
            else if (count == 0 && removed.length() == 1) erased(text);
            editing = false;
        }

        private void typed(Editable text) {
            char c = text.charAt(start);
            int next = start + 1;
            char after = next < text.length() ? text.charAt(next) : ' ';
            int open = OPEN.indexOf(c);
            boolean quote = c == '"' || c == '\'';
            if (open >= 0 && removed.length() > 0) { // есть выделение: оборачиваем его
                text.insert(next, removed + CLOSE.charAt(open));
                android.text.Selection.setSelection(text, next, next + removed.length());
                return;
            }
            if (removed.length() > 0) return;
            if (CLOSE.indexOf(c) >= 0 && after == c) { // такой знак уже стоит: перешагиваем
                text.delete(next, next + 1);
                return;
            }
            if (open < 0 || Character.isLetterOrDigit(after)) return;
            String pair = String.valueOf(CLOSE.charAt(open));
            if (quote && start > 0) {
                char previous = text.charAt(start - 1);
                if (start > 1 && previous == c && text.charAt(start - 2) == c) pair = "" + c + c + c;
                else if (previous == c) return;
                // апостроф внутри слова не удваиваем, но f"..." и r"..." работают
                else if (Character.isLetterOrDigit(previous) && "frbFRB".indexOf(previous) < 0) return;
            }
            text.insert(next, pair);
            android.text.Selection.setSelection(text, next);
        }

        // стёрли открывающий знак пустой пары: убираем и закрывающий
        private void erased(Editable text) {
            int open = OPEN.indexOf(removed.charAt(0));
            if (open >= 0 && start < text.length() && text.charAt(start) == CLOSE.charAt(open))
                text.delete(start, start + 1);
        }
    }

    // редактор с нумерацией строк
    private static class CodeEditor extends EditText {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int gutter;

        CodeEditor(android.content.Context context) {
            super(context);
            float dp = getResources().getDisplayMetrics().density;
            gutter = (int) (44 * dp);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextSize(12 * dp);
            paint.setTextAlign(Paint.Align.RIGHT);
            setPadding(gutter + (int) (10 * dp), 0, 0, 0);
        }

        // Прокрутка пальцем во все стороны с инерцией. Без неё Android
        // при свайпе двигает курсор вместо текста.
        private final OverScroller scroller = new OverScroller(getContext());
        private VelocityTracker tracker;
        private float downX, downY, lastX, lastY;
        private boolean dragging;

        private int maxX() {
            float widest = 0;
            for (int i = 0; i < getLineCount(); i++) widest = Math.max(widest, getLayout().getLineWidth(i));
            return Math.max(0, (int) widest + getTotalPaddingLeft() + getTotalPaddingRight() - getWidth());
        }

        private int maxY() {
            return Math.max(0, getLayout().getHeight() + getTotalPaddingTop() + getTotalPaddingBottom() - getHeight());
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (getLayout() == null) return super.onTouchEvent(e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                scroller.forceFinished(true);
                if (tracker != null) tracker.recycle();
                tracker = VelocityTracker.obtain();
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                dragging = false;
            }
            if (tracker != null) tracker.addMovement(e);
            if (action == MotionEvent.ACTION_MOVE) {
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                // после долгого нажатия не перехватываем: это выделение текста
                if (!dragging && Math.hypot(e.getX() - downX, e.getY() - downY) > slop
                        && e.getEventTime() - e.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                    dragging = true;
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.onTouchEvent(cancel);
                    cancel.recycle();
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    int x = getScrollX() + Math.round(lastX - e.getX());
                    int y = getScrollY() + Math.round(lastY - e.getY());
                    scrollTo(Math.max(0, Math.min(x, maxX())), Math.max(0, Math.min(y, maxY())));
                    lastX = e.getX();
                    lastY = e.getY();
                    return true;
                }
            }
            if (dragging && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                if (action == MotionEvent.ACTION_UP && tracker != null) {
                    tracker.computeCurrentVelocity(1000);
                    scroller.fling(getScrollX(), getScrollY(), (int) -tracker.getXVelocity(), (int) -tracker.getYVelocity(),
                        0, maxX(), 0, maxY());
                    postInvalidateOnAnimation();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override public void computeScroll() {
            if (scroller != null && scroller.computeScrollOffset()) {
                scrollTo(scroller.getCurrX(), scroller.getCurrY());
                postInvalidateOnAnimation();
            } else super.computeScroll();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int left = getScrollX(), top = getScrollY();
            paint.setColor(0xFF2A2A2E);
            canvas.drawRect(left, top, left + gutter, top + getHeight(), paint);
            paint.setColor(0xFF8A8A90);
            for (int i = 0; i < getLineCount(); i++) {
                int y = getLineBounds(i, null);
                if (y < top) continue;
                if (y > top + getHeight() + getLineHeight()) break;
                canvas.drawText(String.valueOf(i + 1), left + gutter * 0.82f, y, paint);
            }
        }
    }

    private LinearLayout screen(int color) {
        LinearLayout layout = column();
        layout.setBackgroundColor(color);
        layout.setClickable(true);
        if (color == DARK) layout.setVisibility(View.GONE);
        return layout;
    }

    private LinearLayout header(String left, View.OnClickListener onLeft, String title, String right, View.OnClickListener onRight) {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(PANEL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(icon(left, Color.WHITE, onLeft));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(18);
        name.setTextColor(Color.WHITE);
        bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(icon(right, YELLOW, onRight));
        return bar;
    }

    private TextView icon(String text, int color, View.OnClickListener action) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(24);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        int size = (int) (56 * getResources().getDisplayMetrics().density);
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        view.setOnClickListener(action);
        if (action != null) press(view);
        return view;
    }

    private void press(View view) {
        view.setOnTouchListener((v, event) -> {
            int a = event.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.9f).scaleY(0.9f).alpha(0.7f).setStartDelay(0).setDuration(90).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1).scaleY(1).alpha(1).setStartDelay(0).setDuration(180).start();
            return false;
        });
    }

    private void menu(String text, Runnable action) {
        TextView item = new TextView(this);
        item.setText(text);
        item.setTextSize(18);
        item.setTextColor(Color.WHITE);
        item.setPadding(48, 48, 48, 48);
        item.setOnClickListener(v -> { drawer(false); action.run(); });
        press(item);
        drawer.addView(item);
    }

    // убирает клавиатуру и жёлтую каплю курсора (она рисуется поверх всех окон)
    private void unfocus() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(home.getWindowToken(), 0);
        home.requestFocus();
    }

    private void drawer(boolean open) {
        if (open) {
            unfocus();
            for (int i = 0; i < drawer.getChildCount(); i++) {
                View item = drawer.getChildAt(i);
                item.setAlpha(0);
                item.setTranslationX(-60);
                item.animate().alpha(1).translationX(0).setStartDelay(60 + i * 45L).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator(2)).start();
            }
            shade.setAlpha(0);
            shade.setVisibility(View.VISIBLE);
        }
        drawer.animate().translationX(open ? 0 : -drawer.getWidth()).setDuration(280).setInterpolator(new DecelerateInterpolator(2)).withLayer().start();
        shade.animate().alpha(open ? 1 : 0).setDuration(280)
            .withEndAction(() -> { if (!open) shade.setVisibility(View.GONE); }).start();
    }

    private void show(View screen) {
        unfocus();
        if (screen == output) library.setVisibility(View.GONE);
        screen.animate().cancel();
        screen.setTranslationX(getResources().getDisplayMetrics().widthPixels);
        screen.setVisibility(View.VISIBLE);
        screen.animate().translationX(0).setDuration(300).setInterpolator(new DecelerateInterpolator(2)).withLayer().start();
    }

    private void hide(View screen) {
        unfocus();
        screen.animate().translationX(screen.getWidth()).setDuration(250).setInterpolator(new DecelerateInterpolator())
            .withLayer().withEndAction(() -> screen.setVisibility(View.GONE)).start();
    }

    private static final Pattern SYNTAX = Pattern.compile(
        "(#[^\\n]*)"
        + "|(\"\"\"[\\s\\S]*?\"\"\"|\'\'\'[\\s\\S]*?\'\'\'|\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"|'[^'\\\\\\n]*+(?:\\\\.[^'\\\\\\n]*+)*+')"
        + "|\\b(False|None|True|and|as|assert|async|await|break|class|continue|def|del|elif|else|except|finally|for|from|global|if|import|in|is|lambda|nonlocal|not|or|pass|raise|return|try|while|with|yield)\\b"
        + "|\\b(print|input|len|range|int|str|float|list|dict|set|tuple|open|type|sum|min|max|abs|enumerate|zip|map|filter|sorted|bool|super|isinstance)\\b(?=\\s*\\()"
        + "|(?<=def |class )(\\w+)"
        + "|\\b(\\d+(?:\\.\\d+)?)\\b");
    // комментарии, строки, ключевые слова, встроенные функции, имена, числа
    private static final int[] COLORS = {0xFFE06C6C, 0xFF7FCB6B, 0xFFFF9D3C, 0xFFC792EA, 0xFF5CADFF, 0xFF56C8D8};

    private void highlight() {
        Editable text = code.getText();
        for (ForegroundColorSpan span : text.getSpans(0, text.length(), ForegroundColorSpan.class)) text.removeSpan(span);
        if (text.length() > 20000) return; // большие файлы без подсветки, чтобы не тормозило
        Matcher m = SYNTAX.matcher(text);
        while (m.find())
            for (int g = 1; g <= COLORS.length; g++)
                if (m.group(g) != null) text.setSpan(new ForegroundColorSpan(COLORS[g - 1]), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    @Override public void onBackPressed() {
        if (shade.getVisibility() == View.VISIBLE) drawer(false);
        else if (output.getVisibility() == View.VISIBLE) hide(output);
        else if (library.getVisibility() == View.VISIBLE) hide(library);
        else if (busy) moveTaskToBack(true); // скрипт продолжает работать
        else super.onBackPressed();
    }

    private static String key(String name) { return name.toLowerCase().replaceAll("[-_.]+", "_"); }

    private void filter() {
        java.util.HashSet<String> have = new java.util.HashSet<>();
        for (String n : BUILT_IN.split(" ")) have.add(key(n));
        String[] files = new File(getFilesDir(), "site").list();
        if (files != null) for (String f : files)
            if (f.endsWith(".dist-info")) have.add(key(f.substring(0, f.indexOf('-'))));
        String query = search.getText().toString().trim();
        boolean exact = false;
        rows.clear();
        for (String n : (BUILT_IN + " " + EXTRA).split(" ")) {
            if (key(n).equals(key(query))) exact = true;
            if (n.toLowerCase().contains(query.toLowerCase())) rows.add((have.contains(key(n)) ? "✓ " : "↓ ") + n);
        }
        if (!exact && query.matches("[A-Za-z0-9._-]+")) rows.add((have.contains(key(query)) ? "✓ " : "↓ ") + query);
        adapter.notifyDataSetChanged();
    }

    @Override protected void onPause() {
        super.onPause();
        getPreferences(0).edit().putString("code", code.getText().toString()).apply();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private PyObject module() { return Python.getInstance().getModule("runner"); }

    private void task(String function, String argument) {
        if (busy) { Toast.makeText(this, "Подождите или нажмите ■", Toast.LENGTH_SHORT).show(); return; }
        busy = true;
        if (function.equals("run")) askBattery();
        Intent service = new Intent(this, RunService.class);
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(service);
        else startService(service);
        answers.clear();
        synchronized (pending) { pending.setLength(0); }
        console.setText("");
        new Thread(() -> {
            try { module().callAttr(function, argument, this, getFilesDir().getAbsolutePath()); }
            catch (Exception e) { out(e.getMessage()); }
            busy = false;
            startService(new Intent(this, RunService.class).setAction("stop"));
        }).start();
    }

    // вызывается из Python
    private final StringBuilder pending = new StringBuilder();

    public void out(String text) {
        synchronized (pending) {
            boolean scheduled = pending.length() > 0;
            pending.append(text);
            if (pending.length() > 20000) pending.delete(0, pending.length() - 20000);
            if (!scheduled) console.postDelayed(this::flush, 50);
        }
    }

    private void flush() {
        synchronized (pending) { console.append(pending); pending.setLength(0); }
        if (console.length() > 30000) console.setText(console.getText().subSequence(console.length() - 20000, console.length()));
        scroll.post(() -> scroll.smoothScrollTo(0, console.getBottom()));
    }

    public String ask(String prompt) throws InterruptedException {
        runOnUiThread(() -> prompt(prompt.isEmpty() ? "Ввод" : prompt, answers::offer, () -> answers.offer("")));
        return answers.take();
    }

    private interface Done { void done(String value); }

    private void prompt(String title, Done ok, Runnable cancel) {
        EditText input = new EditText(this);
        new AlertDialog.Builder(this).setTitle(title).setView(input).setCancelable(false)
            .setPositiveButton("OK", (d, w) -> ok.done(input.getText().toString()))
            .setNegativeButton("Отмена", (d, w) -> cancel.run()).show();
    }

    private void pick(String action, int request) {
        Intent i = new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (request == 2) i.putExtra(Intent.EXTRA_TITLE, "script.py");
        startActivityForResult(i, request);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        try {
            if (request == 1) {
                try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] chunk = new byte[4096];
                    for (int n; (n = in.read(chunk)) > 0; ) buffer.write(chunk, 0, n);
                    code.setText(buffer.toString("UTF-8"));
                }
            } else {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(code.getText().toString().getBytes("UTF-8"));
                }
            }
        } catch (Exception e) { out(e.toString()); }
    }
}
