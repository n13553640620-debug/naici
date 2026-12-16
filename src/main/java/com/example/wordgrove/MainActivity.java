package com.example.wordgrove;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final class NaiMember {
        final String name;
        final int drawable;
        final int unlockLevel;

        NaiMember(String name, int drawable, int unlockLevel) {
            this.name = name;
            this.drawable = drawable;
            this.unlockLevel = unlockLevel;
        }
    }

    private static final NaiMember[] FAMILY = {
            new NaiMember("奶蛋", R.drawable.pet_egg, 1),
            new NaiMember("小奶蛙", R.drawable.pet_baby, 2),
            new NaiMember("奶蛙", R.drawable.pet_frog, 3),
            new NaiMember("奶鼠", R.drawable.pet_mouse, 5),
            new NaiMember("奶鸡", R.drawable.pet_chicken, 6),
            new NaiMember("奶猫", R.drawable.pet_cat, 8),
            new NaiMember("奶粉", R.drawable.pet_pink, 9),
            new NaiMember("奶兔", R.drawable.pet_rabbit, 10),
            new NaiMember("奶鱼", R.drawable.pet_fish, 12),
            new NaiMember("奶茶", R.drawable.pet_tea, 13),
            new NaiMember("奶瓶", R.drawable.pet_bottle, 15)
    };

    private SharedPreferences saved;
    private LinearLayout content;
    private int screen = 0;
    private int coins, petExp, wins, learned, streak, milk;
    private int petLevel = 1;
    private int lessonProgress = 0, battleHp = 3, enemyHp = 3;
    private String lastCheckin;
    private int selectedLevel = WordBank.LEVEL_CET4;
    private WordBank wordBank;
    private QuestionFactory questionFactory;
    private Question currentQuestion;
    private TextToSpeech tts;
    private boolean ttsReady;
    private DictionaryAudio audio;
    private ObjectAnimator petAnimator;
    private ImageView petImageView;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SoundPool soundPool;
    private int sfxCorrect;
    private int sfxWrong;
    private int sfxLaugh;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        saved = getSharedPreferences("wordgrove", MODE_PRIVATE);
        coins = saved.getInt("coins", 0);
        petExp = saved.getInt("petExp", 0);
        petLevel = saved.getInt("petLevel", 1 + petExp / 10);
        if (petLevel < 1) {
            petLevel = 1;
        }
        wins = saved.getInt("wins", 0);
        learned = saved.getInt("learned", 0);
        streak = saved.getInt("streak", 0);
        milk = saved.getInt("milk", BuildConfig.INITIAL_MILK);
        lastCheckin = saved.getString("lastCheckin", "");
        if (!saved.contains("milk") && today().equals(lastCheckin)) {
            // 旧版本今天已打卡的用户补发一瓶野生蛙奶
            milk = 1;
            saved.edit().putInt("milk", milk).apply();
        }
        selectedLevel = saved.getInt("level", WordBank.LEVEL_CET4);
        if (selectedLevel != WordBank.LEVEL_CET4
                && selectedLevel != WordBank.LEVEL_CET6
                && selectedLevel != WordBank.LEVEL_MIXED) {
            selectedLevel = WordBank.LEVEL_CET4;
        }

        try {
            wordBank = WordBank.load(this);
        } catch (Exception e) {
            wordBank = WordBank.fallback();
            Toast.makeText(this, "词库加载失败，已使用备用词库", Toast.LENGTH_LONG).show();
        }
        questionFactory = new QuestionFactory(wordBank);

        try {
            tts = new TextToSpeech(this, status -> {
                if (status != TextToSpeech.SUCCESS || tts == null) {
                    return;
                }
                int result = tts.setLanguage(Locale.US);
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA
                        && result != TextToSpeech.LANG_NOT_SUPPORTED;
                if (ttsReady) {
                    tts.setSpeechRate(0.9f);
                    tts.setPitch(1.0f);
                }
            });
        } catch (Exception e) {
            ttsReady = false;
        }

        audio = new DictionaryAudio(this, this::fallbackTts);
        soundPool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        sfxCorrect = soundPool.load(this, R.raw.sfx_correct, 1);
        sfxWrong = soundPool.load(this, R.raw.sfx_wrong, 1);
        sfxLaugh = soundPool.load(this, R.raw.sfx_laugh, 1);
        showScreen(0);
    }

    @Override
    protected void onDestroy() {
        if (petAnimator != null) {
            petAnimator.cancel();
            petAnimator = null;
        }
        if (audio != null) {
            audio.release();
        }
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    private int dp(float value) {
        return (int) (getResources().getDisplayMetrics().density * value + .5f);
    }

    private String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private void persist() {
        saved.edit().putInt("coins", coins).putInt("petExp", petExp).putInt("wins", wins)
                .putInt("learned", learned).putInt("streak", streak)
                .putInt("milk", milk).putInt("petLevel", petLevel)
                .putInt("level", selectedLevel)
                .putString("lastCheckin", lastCheckin).apply();
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private void space(int height) {
        View spacer = new View(this);
        content.addView(spacer, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private void label(String title, String detail) {
        TextView name = text(title, 22, Color.rgb(33, 67, 59), true);
        content.addView(name);
        if (detail != null) {
            TextView subtitle = text(detail, 14, Color.rgb(91, 111, 100), false);
            subtitle.setPadding(0, dp(5), 0, 0);
            content.addView(subtitle);
        }
        space(16);
    }

    private void button(String title, int color, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackground(background(color, 12));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(52));
        params.bottomMargin = dp(10);
        content.addView(button, params);
    }

    private void optionButton(String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackground(background(Color.rgb(69, 126, 113), 12));
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(52));
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        content.addView(button, params);
    }

    private void info(String value) {
        TextView view = text(value, 16, Color.rgb(40, 75, 66), false);
        view.setBackground(background(Color.WHITE, 12));
        view.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        content.addView(view, params);
    }

    private String levelName(int level) {
        if (level == WordBank.LEVEL_CET6) {
            return "CET-6";
        }
        if (level == WordBank.LEVEL_MIXED) {
            return "混合";
        }
        return "CET-4";
    }

    private View levelSelector() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"CET-4", "CET-6", "混合"};
        int[] values = {WordBank.LEVEL_CET4, WordBank.LEVEL_CET6, WordBank.LEVEL_MIXED};
        for (int i = 0; i < labels.length; i++) {
            final int value = values[i];
            boolean active = selectedLevel == value;
            TextView chip = text(labels[i], 14,
                    active ? Color.WHITE : Color.rgb(40, 75, 66), true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(background(
                    active ? Color.rgb(34, 137, 101) : Color.WHITE, 10));
            chip.setOnClickListener(v -> {
                if (selectedLevel == value) {
                    return;
                }
                selectedLevel = value;
                lessonProgress = 0;
                battleHp = 3;
                enemyHp = 3;
                persist();
                showScreen(screen);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(40), 1);
            if (i < labels.length - 1) {
                params.rightMargin = dp(8);
            }
            row.addView(chip, params);
        }
        return row;
    }

    private void showScreen(int destination) {
        screen = destination;
        if (petAnimator != null) {
            petAnimator.cancel();
            petAnimator = null;
        }
        petImageView = null;
        FrameLayout root = new FrameLayout(this);
        ImageView background = new ImageView(this);
        background.setImageResource(R.drawable.app_background);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(background, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.argb(180, 245, 248, 240));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        TextView header = text("奶词     ✦     " + coins + " 金币", 20, Color.WHITE, true);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), 0, dp(20), 0);
        header.setBackgroundColor(Color.rgb(30, 91, 75));
        page.addView(header, new LinearLayout.LayoutParams(-1, dp(60)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(20), dp(20), dp(20));
        scroll.addView(content);

        if (screen == 0) {
            home();
        } else if (screen == 1) {
            lesson();
        } else if (screen == 2) {
            pet();
        } else {
            battle();
        }

        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(Color.WHITE);
        String[] names = {"营地", "学词", "宠物", "对战"};
        for (int i = 0; i < names.length; i++) {
            final int target = i;
            TextView item = text(names[i], 15,
                    i == screen ? Color.rgb(22, 120, 91) : Color.rgb(104, 118, 111),
                    i == screen);
            item.setGravity(Gravity.CENTER);
            item.setOnClickListener(v -> showScreen(target));
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(56), 1));
        }
        page.addView(nav);
    }

    private void home() {
        label("晨光营地", "每天学一点，陪奶蛙家族一起成长");
        content.addView(petScene(220), new LinearLayout.LayoutParams(-1, dp(220)));
        space(18);
        info("当前伙伴  " + currentPetName() + "    图鉴 "
                + unlockedCount() + " / " + FAMILY.length);
        info("野生蛙奶  " + milk + " 瓶    每天打卡可领 1 瓶");
        info("词库  CET-4 " + wordBank.size(WordBank.LEVEL_CET4)
                + " 词   CET-6 " + wordBank.size(WordBank.LEVEL_CET6) + " 词");
        info("答对次数  " + learned + "     连续打卡  " + streak
                + " 天     对战胜利  " + wins);
        boolean checked = today().equals(lastCheckin);
        button(checked ? "今天已打卡" : "领取今日打卡奖励  +1 野生蛙奶",
                Color.rgb(219, 131, 65), () -> {
                    if (today().equals(lastCheckin)) {
                        Toast.makeText(this, "明天再来吧", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long previous = System.currentTimeMillis() - 86400000L;
                    String yesterday = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                            .format(new Date(previous));
                    streak = yesterday.equals(lastCheckin) ? streak + 1 : 1;
                    lastCheckin = today();
                    milk++;
                    Toast.makeText(this, "获得 1 瓶野生蛙奶", Toast.LENGTH_SHORT).show();
                    persist();
                    showScreen(0);
                });
        if (canLevelUp()) {
            button("奶蛙可以升级啦！去升级", Color.rgb(34, 137, 101), () -> showScreen(2));
        }
        button("开始单词冒险", Color.rgb(34, 137, 101), () -> showScreen(1));

        TextView source = text(
                "词库：KyleBing/english-vocabulary · BSD-3-Clause\n"
                        + "宠物：TarelX/Milk-Frog · huangkiki/Dexlab",
                11, Color.rgb(120, 135, 128), false);
        source.setGravity(Gravity.CENTER);
        source.setPadding(0, dp(12), 0, dp(4));
        content.addView(source);
    }

    private void lesson() {
        label("单词冒险", "四六级核心词汇 · 答对 5 题完成一轮");
        content.addView(levelSelector(), new LinearLayout.LayoutParams(-1, -2));
        space(10);
        info("当前词库 " + levelName(selectedLevel)
                + "   本轮进度 " + lessonProgress + " / 5");
        question(false);
    }

    private void question(boolean inBattle) {
        Question q = questionFactory.next(selectedLevel, true);
        if (q == null) {
            info("词库暂时为空，请稍后再试");
            return;
        }
        currentQuestion = q;

        String typeName;
        switch (q.type) {
            case CN_TO_EN:
                typeName = "看义选词";
                break;
            case CLOZE:
                typeName = "选词填空";
                break;
            case SPELL:
                typeName = "拼写单词";
                break;
            case LISTEN:
                typeName = "听音选词";
                break;
            default:
                typeName = "看词选义";
                break;
        }
        TextView tag = text(typeName, 13, Color.rgb(91, 111, 100), true);
        content.addView(tag);
        space(8);

        if (q.type == Question.Type.SPELL) {
            renderSpell(q, inBattle);
            return;
        }

        if (q.type == Question.Type.LISTEN) {
            TextView prompt = text("🔊 听发音，选择正确的单词", 22,
                    Color.rgb(34, 90, 73), true);
            prompt.setGravity(Gravity.CENTER);
            prompt.setBackground(background(Color.WHITE, 14));
            content.addView(prompt, new LinearLayout.LayoutParams(-1, dp(90)));
            space(10);
            button("🔊 再听一遍", Color.rgb(219, 131, 65), () -> speakByUser(q.word.word));
            speakQueued(q.word.word);
        } else if (q.type == Question.Type.CLOZE) {
            TextView sentence = text(q.prompt, 20, Color.rgb(34, 90, 73), false);
            sentence.setBackground(background(Color.WHITE, 14));
            sentence.setPadding(dp(16), dp(16), dp(16), dp(16));
            sentence.setLineSpacing(dp(4), 1f);
            content.addView(sentence, new LinearLayout.LayoutParams(-1, -2));
            space(10);
            button("🔊 听发音（提示）", Color.rgb(219, 131, 65), () -> speakByUser(q.word.word));
            info(q.instruction);
        } else if (q.type == Question.Type.EN_TO_CN) {
            TextView prompt = text(q.word.word, 34, Color.rgb(34, 90, 73), true);
            prompt.setGravity(Gravity.CENTER);
            prompt.setBackground(background(Color.WHITE, 14));
            content.addView(prompt, new LinearLayout.LayoutParams(-1, dp(100)));
            if (!q.word.phonetic.isEmpty()) {
                TextView phonetic = text(q.word.phonetic, 16,
                        Color.rgb(91, 111, 100), false);
                phonetic.setGravity(Gravity.CENTER);
                content.addView(phonetic);
            }
            space(10);
            button("🔊 播放发音", Color.rgb(219, 131, 65), () -> speakByUser(q.word.word));
            info(q.instruction);
            speakQueued(q.word.word);
        } else {
            TextView prompt = text(q.prompt, 24, Color.rgb(34, 90, 73), true);
            prompt.setGravity(Gravity.CENTER);
            prompt.setBackground(background(Color.WHITE, 14));
            prompt.setPadding(dp(16), dp(16), dp(16), dp(16));
            prompt.setLineSpacing(dp(4), 1f);
            content.addView(prompt, new LinearLayout.LayoutParams(-1, -2));
            space(10);
            button("🔊 听发音（提示）", Color.rgb(219, 131, 65), () -> speakByUser(q.word.word));
            info(q.instruction);
        }

        for (int i = 0; i < q.options.size(); i++) {
            final int index = i;
            optionButton(q.options.get(i),
                    () -> answer(index == q.answerIndex, q.correctAnswer, inBattle));
        }
    }

    private void renderSpell(Question q, boolean inBattle) {
        TextView prompt = text(q.prompt, 26, Color.rgb(34, 90, 73), true);
        prompt.setGravity(Gravity.CENTER);
        prompt.setBackground(background(Color.WHITE, 14));
        prompt.setPadding(dp(16), dp(18), dp(16), dp(18));
        content.addView(prompt, new LinearLayout.LayoutParams(-1, -2));
        space(10);

        String hintText = q.masked;
        if (!q.word.phonetic.isEmpty()) {
            hintText = q.word.phonetic + "\n" + hintText;
        }
        TextView hint = text(hintText, 18, Color.rgb(69, 126, 113), true);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(4), 1f);
        content.addView(hint);
        space(12);
        button("🔊 听发音", Color.rgb(219, 131, 65), () -> speakByUser(q.word.word));
        speakQueued(q.word.word);

        EditText input = new EditText(this);
        input.setHint("输入英文单词");
        input.setTextSize(20);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setBackground(background(Color.WHITE, 12));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        content.addView(input, new LinearLayout.LayoutParams(-1, dp(56)));
        space(10);

        Runnable submit = () -> {
            String typed = input.getText().toString().trim();
            if (typed.isEmpty()) {
                Toast.makeText(this, "先输入单词", Toast.LENGTH_SHORT).show();
                return;
            }
            answer(typed.equalsIgnoreCase(q.word.word), q.word.word, inBattle);
        };
        button("提交答案", Color.rgb(34, 137, 101), submit);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });

        TextView skip = text("不会，显示答案", 14, Color.rgb(104, 118, 111), false);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(0, dp(8), 0, dp(8));
        skip.setOnClickListener(v -> answer(false, q.word.word, inBattle));
        content.addView(skip);
    }

    private void answer(boolean correct, String correctAnswer, boolean inBattle) {
        if (correct) {
            coins += 3;
            learned++;
            petExp++;
            if (inBattle) {
                enemyHp--;
            } else {
                lessonProgress++;
            }
            playSfx(sfxCorrect);
            String message = "答对了！+3 金币";
            if (canLevelUp()) {
                message += "  经验已满，可升级！";
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        } else {
            if (inBattle) {
                battleHp--;
            }
            playSfx(sfxWrong);
            Toast.makeText(this, "正确答案是：" + correctAnswer, Toast.LENGTH_SHORT).show();
        }
        if (inBattle && enemyHp <= 0) {
            wins++;
            coins += 20;
            battleHp = 3;
            enemyHp = 3;
            Toast.makeText(this, "战斗胜利！+20 金币", Toast.LENGTH_LONG).show();
        } else if (inBattle && battleHp <= 0) {
            battleHp = 3;
            enemyHp = 3;
            Toast.makeText(this, "这次没赢，再试一次！", Toast.LENGTH_LONG).show();
        } else if (!inBattle && lessonProgress >= 5) {
            coins += 20;
            lessonProgress = 0;
            Toast.makeText(this, "闯关完成！+20 金币", Toast.LENGTH_LONG).show();
        }
        if (currentQuestion != null) {
            speak(currentQuestion.word.word);
        }
        persist();
        showScreen(inBattle ? 3 : 1);
    }

    private void playSfx(int soundId) {
        if (soundPool != null && soundId != 0) {
            soundPool.play(soundId, 0.85f, 0.85f, 1, 0, 1f);
        }
    }

    private void speak(String value) {
        if (audio != null) {
            audio.playNow(value);
        }
    }

    private void speakQueued(String value) {
        if (audio != null) {
            audio.enqueue(value);
        }
    }

    private void speakByUser(String value) {
        if (audio != null) {
            audio.playNow(value);
        }
    }

    private void fallbackTts(String value) {
        if (tts != null && ttsReady && value != null && !value.isEmpty()) {
            tts.speak(value, TextToSpeech.QUEUE_FLUSH, null, "word");
        } else {
            Toast.makeText(this, "语音暂时不可用", Toast.LENGTH_SHORT).show();
        }
    }

    private int petLevel() {
        return petLevel;
    }

    private boolean canLevelUp() {
        return petExp >= petLevel * 10;
    }

    private void levelUp() {
        if (!canLevelUp()) {
            Toast.makeText(this, "经验还不够，继续学习或喂养吧", Toast.LENGTH_SHORT).show();
            return;
        }
        int beforeUnlocked = unlockedCount();
        petLevel++;
        persist();
        int afterUnlocked = unlockedCount();
        String message = "升级到 Lv." + petLevel + "！";
        if (afterUnlocked > beforeUnlocked) {
            message = afterUnlocked >= FAMILY.length
                    ? "🎉 奶蛙家族全收集！"
                    : "升级到 Lv." + petLevel + "！解锁 " + FAMILY[afterUnlocked - 1].name;
        }
        showScreen(2);
        if (petImageView != null) {
            petImageView.post(this::playLaughAnimation);
        }
        playSfx(sfxLaugh);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void playLaughAnimation() {
        final ImageView view = petImageView;
        if (view == null) {
            return;
        }
        if (view.getWidth() == 0) {
            view.post(this::playLaughAnimation);
            return;
        }
        if (petAnimator != null) {
            petAnimator.cancel();
            petAnimator = null;
        }
        view.setPivotX(view.getWidth() / 2f);
        view.setPivotY(view.getHeight() * 0.92f);
        PropertyValuesHolder sx = PropertyValuesHolder.ofFloat("scaleX",
                1f, 0.94f, 1.08f, 0.93f, 1.07f, 0.95f, 1.05f, 0.97f, 1.03f, 1f);
        PropertyValuesHolder sy = PropertyValuesHolder.ofFloat("scaleY",
                1f, 1.10f, 0.90f, 1.09f, 0.91f, 1.07f, 0.94f, 1.04f, 0.98f, 1f);
        PropertyValuesHolder rot = PropertyValuesHolder.ofFloat("rotation",
                0f, -8f, 8f, -7f, 7f, -5f, 5f, -3f, 3f, 0f);
        PropertyValuesHolder ty = PropertyValuesHolder.ofFloat("translationY",
                0f, -dp(10), 0f, -dp(9), 0f, -dp(7), 0f, -dp(5), 0f, 0f);
        petAnimator = ObjectAnimator.ofPropertyValuesHolder(view, sx, sy, rot, ty);
        petAnimator.setDuration(3000);
        petAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        petAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (view != petImageView) {
                    return;
                }
                view.setRotation(0f);
                view.setTranslationY(0f);
                view.setScaleX(1f);
                view.setScaleY(1f);
                animatePet(view);
            }
        });
        petAnimator.start();
    }

    private int unlockedCount() {
        int level = petLevel();
        int count = 0;
        for (NaiMember member : FAMILY) {
            if (level >= member.unlockLevel) {
                count++;
            }
        }
        return count;
    }

    private boolean fullCollection() {
        return unlockedCount() >= FAMILY.length;
    }

    private NaiMember currentMember() {
        int index = Math.min(unlockedCount(), FAMILY.length) - 1;
        if (index < 0) {
            index = 0;
        }
        return FAMILY[index];
    }

    private String currentPetName() {
        return fullCollection() ? "奶蛙家族" : currentMember().name;
    }

    private int currentPetRes() {
        return fullCollection() ? R.drawable.pet_family : currentMember().drawable;
    }

    private String nextUnlockText() {
        int unlocked = unlockedCount();
        if (unlocked >= FAMILY.length) {
            return "🎉 奶蛙家族已全收集";
        }
        NaiMember next = FAMILY[unlocked];
        return "下一伙伴：" + next.name + "（Lv." + next.unlockLevel + " 解锁）";
    }

    private View petScene(int heightDp) {
        FrameLayout frame = new FrameLayout(this);
        frame.addView(new SceneView(), new FrameLayout.LayoutParams(-1, -1));
        ImageView pet = new ImageView(this);
        pet.setImageResource(currentPetRes());
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        petImageView = pet;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1);
        params.setMargins(dp(20), dp(6), dp(20), dp(4));
        frame.addView(pet, params);
        animatePet(pet);
        return frame;
    }

    private void animatePet(ImageView view) {
        PropertyValuesHolder sx = PropertyValuesHolder.ofFloat("scaleX", 1f, 1.035f, 1f);
        PropertyValuesHolder sy = PropertyValuesHolder.ofFloat("scaleY", 1f, 1.035f, 1f);
        petAnimator = ObjectAnimator.ofPropertyValuesHolder(view, sx, sy);
        petAnimator.setDuration(1800);
        petAnimator.setRepeatCount(ValueAnimator.INFINITE);
        petAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        petAnimator.start();
    }

    private void addMilkInfo() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(background(Color.WHITE, 12));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.milk_carton);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(54), dp(72)));
        TextView tv = text("野生蛙奶  " + milk + " 瓶\n每天打卡可领 1 瓶，喂养 +5 成长",
                15, Color.rgb(40, 75, 66), false);
        tv.setPadding(dp(12), 0, 0, 0);
        tv.setLineSpacing(dp(3), 1f);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        content.addView(row, params);
    }

    private void pet() {
        label("奶蛙家族", "从奶蛋开始，一路收集奶蛙家族");
        content.addView(petScene(220), new LinearLayout.LayoutParams(-1, dp(220)));
        space(18);
        int level = petLevel();
        info("当前伙伴  " + currentPetName() + "    等级 " + level
                + "    成长值 " + petExp + " / " + (level * 10)
                + (canLevelUp() ? "    经验已满，可升级！" : ""));
        info(nextUnlockText() + "    图鉴 " + unlockedCount() + " / " + FAMILY.length);
        addMilkInfo();
        button("喂野生蛙奶  -1瓶  +5成长",
                Color.rgb(219, 131, 65), () -> {
                    if (milk <= 0) {
                        Toast.makeText(this, "没有野生蛙奶，先去打卡领一瓶吧",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    milk--;
                    petExp += 5;
                    persist();
                    String message = canLevelUp() ? "成长 +5，可以升级啦！" : "成长 +5";
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    showScreen(2);
                });
        boolean canUpgrade = canLevelUp();
        button(canUpgrade
                        ? "升级到 Lv." + (level + 1) + "！"
                        : "经验不足  " + petExp + " / " + (level * 10),
                canUpgrade ? Color.rgb(34, 137, 101) : Color.rgb(160, 172, 165),
                () -> {
                    if (!canLevelUp()) {
                        Toast.makeText(this, "经验还不够，继续学习或喂养吧",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    levelUp();
                });
        addFamilyCollection(level);
    }

    private void addFamilyCollection(int level) {
        int unlocked = unlockedCount();
        info("奶蛙家族图鉴  " + unlocked + " / " + FAMILY.length
                + (unlocked == FAMILY.length ? "   🎉 全收集！" : ""));
        int columns = 3;
        for (int start = 0; start < FAMILY.length; start += columns) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < columns; c++) {
                int index = start + c;
                if (index >= FAMILY.length) {
                    View spacer = new View(this);
                    row.addView(spacer, new LinearLayout.LayoutParams(0, dp(1), 1));
                    continue;
                }
                NaiMember member = FAMILY[index];
                boolean open = level >= member.unlockLevel;
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setBackground(background(
                        open ? Color.WHITE : Color.rgb(232, 238, 232), 12));
                card.setPadding(dp(6), dp(8), dp(6), dp(8));
                ImageView icon = new ImageView(this);
                icon.setImageResource(member.drawable);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setAlpha(open ? 1f : 0.22f);
                card.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));
                TextView name = text(open ? member.name : "Lv." + member.unlockLevel + " 解锁",
                        12, open ? Color.rgb(40, 75, 66) : Color.rgb(130, 145, 138), open);
                name.setGravity(Gravity.CENTER);
                name.setPadding(0, dp(4), 0, 0);
                card.addView(name);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
                params.setMargins(dp(4), 0, dp(4), dp(8));
                row.addView(card, params);
            }
            content.addView(row);
        }
        if (unlocked == FAMILY.length) {
            space(6);
            info("🎉 奶蛙家族全收集！奖励海报已解锁，点击查看大图");
            ImageView poster = new ImageView(this);
            poster.setImageResource(R.drawable.reward_poster);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(background(Color.rgb(255, 249, 226), 16));
            poster.setPadding(dp(8), dp(8), dp(8), dp(8));
            poster.setOnClickListener(v -> showPosterDialog());
            content.addView(poster, new LinearLayout.LayoutParams(-1, dp(220)));
            space(10);
        }
    }

    private void showPosterDialog() {
        ImageView image = new ImageView(this);
        image.setImageResource(R.drawable.reward_poster);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(Color.BLACK);
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        image.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(image);
        dialog.show();
    }

    private void battle() {
        label("森林训练场", "答对单词攻击，答错会受到一次攻击");
        content.addView(petScene(190), new LinearLayout.LayoutParams(-1, dp(190)));
        space(12);
        content.addView(levelSelector(), new LinearLayout.LayoutParams(-1, -2));
        space(10);
        info("当前词库 " + levelName(selectedLevel)
                + "   " + currentPetName() + " " + battleHp
                + " / 3 生命       对手 " + enemyHp + " / 3 生命");
        question(true);
    }

    private class SceneView extends View {
        private final Paint paint = new Paint(3);

        SceneView() {
            super(MainActivity.this);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        private void color(int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        private void oval(Canvas c, int color, float left, float top,
                          float right, float bottom) {
            color(color);
            c.drawOval(left, top, right, bottom, paint);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float sx = getWidth() / 360f, sy = getHeight() / 220f;
            canvas.save();
            canvas.scale(sx, sy);
            color(Color.rgb(177, 224, 216));
            canvas.drawRoundRect(new RectF(0, 0, 360, 220), 18, 18, paint);
            // soft clouds
            oval(canvas, 0x55FFFFFF, 26, 30, 112, 58);
            oval(canvas, 0x55FFFFFF, 58, 18, 138, 58);
            oval(canvas, 0x44FFFFFF, 246, 40, 322, 66);
            // sun with halo
            oval(canvas, 0x33FFF0B0, 250, 8, 336, 94);
            oval(canvas, Color.rgb(255, 229, 161), 266, 22, 316, 72);
            // hills
            oval(canvas, Color.rgb(117, 190, 148), -65, 118, 195, 265);
            oval(canvas, Color.rgb(85, 159, 120), 115, 116, 430, 265);
            // trees framing the pet
            oval(canvas, Color.rgb(42, 112, 84), 18, 117, 54, 190);
            oval(canvas, Color.rgb(42, 112, 84), 308, 100, 350, 184);
            oval(canvas, Color.rgb(60, 132, 98), 4, 86, 68, 140);
            oval(canvas, Color.rgb(60, 132, 98), 290, 68, 360, 126);
            // little flowers
            oval(canvas, Color.rgb(255, 230, 180), 42, 164, 54, 176);
            oval(canvas, Color.rgb(255, 230, 180), 306, 150, 318, 162);
            oval(canvas, Color.rgb(255, 190, 200), 70, 182, 80, 192);
            // ground shadow for the pet
            oval(canvas, 0x22304F3D, 108, 190, 252, 214);
            canvas.restore();
        }
    }
}
