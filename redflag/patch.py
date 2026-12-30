"""Превращает исходники Telegram в Red Flag. Запускается при сборке из корня репозитория."""
import glob, os, re, shutil, sys

link = os.environ.get("GROUP_LINK", "").strip()
if not re.fullmatch(r"https://t\.me/[A-Za-z0-9_+\-/]+", link):
    sys.exit("Add secret GROUP_LINK: https://t.me/...")

M = "TMessagesProj/src/main/"


def edit(path, old, new):
    text = open(path, encoding="utf-8").read()
    if text.count(old) != 1:
        sys.exit("Source changed, cannot patch %s: %s" % (path, old))
    open(path, "w", encoding="utf-8").write(text.replace(old, new))


# название
for path in glob.glob(M + "res/values*/strings.xml"):
    text = open(path, encoding="utf-8").read()
    text = re.sub(r'(<string name="AppName(?:Beta)?">)[^<]*(</string>)', r"\1Red Flag\2", text)
    open(path, "w", encoding="utf-8").write(text)

# значок
os.makedirs(M + "res/drawable-xxhdpi", exist_ok=True)
shutil.copy("redflag/icon.png", M + "res/drawable-xxhdpi/redflag_icon.png")
for path in (M + "AndroidManifest.xml", "TMessagesProj/config/release/AndroidManifest_standalone.xml"):
    text = open(path, encoding="utf-8").read()
    text = re.sub(r'(android:(?:icon|roundIcon))="@mipmap/[A-Za-z0-9_]*(?:launcher)[A-Za-z0-9_]*"',
                  r'\1="@drawable/redflag_icon"', text)
    open(path, "w", encoding="utf-8").write(text)

# боковая панель
os.makedirs(M + "java/org/telegram/redflag", exist_ok=True)
for path in glob.glob("redflag/java/*.java"):
    shutil.copy(path, M + "java/org/telegram/redflag/")
open(M + "res/values/redflag.xml", "w", encoding="utf-8").write("""<resources>
    <style name="RedFlagPanel" parent="android:Theme.DeviceDefault.Light.NoActionBar">
        <item name="android:windowIsTranslucent">true</item>
        <item name="android:windowBackground">@android:color/transparent</item>
    </style>
</resources>
""")
edit(M + "AndroidManifest.xml", "</application>", """
        <activity android:name="org.telegram.redflag.PanelActivity" android:exported="false"
            android:theme="@style/RedFlagPanel" />
        <receiver android:name="org.telegram.redflag.Reminders" android:exported="true">
            <intent-filter><action android:name="android.intent.action.BOOT_COMPLETED" /></intent-filter>
        </receiver>
        <provider android:name="org.telegram.redflag.Photos" android:authorities="${applicationId}.redflag"
            android:exported="false" android:grantUriPermissions="true" />
    </application>""")

# группа при запуске и кнопка переключения
J = M + "java/org/telegram/ui/LaunchActivity.java"
call = "handleIntent(getIntent(), false, savedInstanceState != null, false, null, true, true);\n"
edit(J, call, call + "        redFlagButton();\n")

# Открываем группу каждый раз, когда приложение появляется на экране со списком чатов.
# С задержкой: во время самого запуска ссылка не открывается.
start = "    protected void onStart() {\n        super.onStart();\n        isStarted = true;\n"
edit(J, start, start + """        frameLayout.postDelayed(() -> {
            if (isStarted && !isFinishing() && UserConfig.getInstance(currentAccount).isClientActivated()
                    && actionBarLayout.getFragmentStack().size() == 1) {
                redFlagOpenGroup();
            }
        }, 800);
""")

edit(J, "    @Override\n    public void onNewIntent(Intent intent) {\n", """    private void redFlagOpenGroup() {
        handleIntent(new Intent(Intent.ACTION_VIEW, Uri.parse("%s"), this, LaunchActivity.class),
                true, false, false, null, true, true);
    }

    // одна кнопка: из чата в «обычный режим» (список чатов), из списка обратно в группу
    private void redFlagButton() {
        final android.widget.TextView button = new android.widget.TextView(this);
        button.setText("\\u21c4");
        button.setContentDescription("Red Flag / обычный режим");
        button.setTextSize(22);
        button.setTextColor(0xffffffff);
        button.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(0xccb3121f);
        button.setBackground(circle);
        button.setOnClickListener(v -> {
            int size = actionBarLayout.getFragmentStack().size();
            if (size > 1) {
                while (actionBarLayout.getFragmentStack().size() > 2) {
                    actionBarLayout.removeFragmentFromStack(1);
                }
                actionBarLayout.closeLastFragment(true);
            } else {
                redFlagOpenGroup();
            }
        });
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(
                AndroidUtilities.dp(44), AndroidUtilities.dp(44), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        place.rightMargin = AndroidUtilities.dp(6);
        addContentView(button, place);
        // кнопка боковой панели под кнопкой переключения
        final android.widget.TextView menu = new android.widget.TextView(this);
        menu.setText("\\u2630");
        menu.setContentDescription("Панель Red Flag");
        menu.setTextSize(20);
        menu.setTextColor(0xffffffff);
        menu.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable();
        round.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        round.setColor(0xccb3121f);
        menu.setBackground(round);
        menu.setOnClickListener(v -> startActivity(new Intent(this, org.telegram.redflag.PanelActivity.class)));
        FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(
                AndroidUtilities.dp(44), AndroidUtilities.dp(44), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        below.rightMargin = AndroidUtilities.dp(6);
        below.topMargin = AndroidUtilities.dp(104);
        addContentView(menu, below);
        // до входа в аккаунт кнопка не нужна
        button.post(new Runnable() {
            @Override
            public void run() {
                button.setVisibility(UserConfig.getInstance(currentAccount).isClientActivated()
                        ? View.VISIBLE : View.GONE);
                menu.setVisibility(button.getVisibility());
                if (!isFinishing()) button.postDelayed(this, 1000);
            }
        });
    }

    @Override
    public void onNewIntent(Intent intent) {
""" % link)
