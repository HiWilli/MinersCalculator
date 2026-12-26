using System;
using System.Drawing;
using System.Linq;
using System.Threading;
using System.Windows.Forms;

namespace SCMinersOverlay
{
    static class Program
    {
        /** Номер сборки: CI передаёт -p:Version=1.0.<номер запуска>, как у релиза; локальная сборка — 1.0.0. */
        public static string Version
        {
            get
            {
                var v = typeof(Program).Assembly.GetName().Version;
                return $"{v.Major}.{v.Minor}.{v.Build}";
            }
        }

        [STAThread]
        static void Main()
        {
            using (var single = new Mutex(true, "SCMinersOverlay.single", out bool first))
            {
                if (!first) { MessageBox.Show("SC Miners Overlay уже запущен — значок в трее.", "SC Miners Overlay"); return; }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new OverlayApp());
            }
        }
    }

    /** Значок в трее, горячие клавиши и окно табло. */
    sealed class OverlayApp : ApplicationContext
    {
        const int HK_TOGGLE = 1, HK_PROFILE = 2, HK_MOVE = 3, HK_LEFT = 4, HK_RIGHT = 5, HK_UP = 6, HK_DOWN = 7, HK_MORE = 8, HK_LESS = 9;
        readonly Settings settings;
        readonly OverlayWindow overlay;
        readonly NotifyIcon tray;
        readonly HotkeyWindow keys;
        readonly KeyboardHook hook;
        readonly SignatureWatcher watcher;
        SettingsForm form;

        public OverlayApp()
        {
            bool firstRun = !System.IO.File.Exists(Settings.PathForCheck);
            settings = Settings.Load();
            overlay = new OverlayWindow(settings);
            overlay.Moved += () => form?.SyncFromProfile();
            overlay.Redraw();
            if (settings.Visible) overlay.Show();

            // Shift+Alt, а не Ctrl+Alt: Ctrl в Star Citizen — «лечь» / стрейф вниз и срабатывал в игре при каждом нажатии.
            // F6–F8, а не F9: F9 занят оверлеем Escobarium — обе программы работают вместе.
            keys = new HotkeyWindow(OnHotkey);
            const uint CA = Native.MOD_SHIFT | Native.MOD_ALT | Native.MOD_NOREPEAT;
            var failed = new[] { (HK_TOGGLE, Keys.F6), (HK_PROFILE, Keys.F7), (HK_MOVE, Keys.F8) }
                .Where(k => !Native.RegisterHotKey(keys.Handle, k.Item1, CA, (uint)k.Item2)).Select(k => "Shift+Alt+" + k.Item2).ToList();

            // Star Citizen, пока он активен, не пропускает клавиши RegisterHotKey (raw input), поэтому основное —
            // низкоуровневый перехват клавиатуры; RegisterHotKey остаётся запасным путём вне игры.
            hook = new KeyboardHook(HookKey, keys.Handle);

            watcher = new SignatureWatcher(v => { if (settings.Visible) overlay.ShowSignature(v); });
            SyncWatcher();

            tray = new NotifyIcon
            {
                Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath),
                Text = "SC Miners Overlay — сигнатуры руд",
                Visible = true,
                ContextMenuStrip = new ContextMenuStrip(),
            };
            tray.ContextMenuStrip.Opening += (a, b) => BuildMenu();
            tray.DoubleClick += (a, b) => ShowSettings();
            if (failed.Count > 0)
                tray.ShowBalloonTip(6000, "SC Miners Overlay", "Не удалось занять клавиши " + string.Join(", ", failed) + " — их использует другая программа. Табло управляется из трея.", ToolTipIcon.Warning);
            if (firstRun) ShowSettings();
        }

        void BuildMenu()
        {
            var m = tray.ContextMenuStrip; m.Items.Clear();
            m.Items.Add(new ToolStripMenuItem("Показывать табло", null, (a, b) => ToggleVisible()) { Checked = settings.Visible, ShortcutKeyDisplayString = "Shift+Alt+F6" });
            var ships = new ToolStripMenuItem("Корабль") { ShortcutKeyDisplayString = "Shift+Alt+F7" };
            for (int i = 0; i < settings.Profiles.Count; i++)
            {
                int k = i;
                ships.DropDownItems.Add(new ToolStripMenuItem(settings.Profiles[i].Name, null, (a, b) => SelectProfile(k)) { Checked = i == settings.Active });
            }
            m.Items.Add(ships);
            m.Items.Add(new ToolStripMenuItem("Переместить табло", null, (a, b) => SetMove(!overlay.MoveMode)) { Checked = overlay.MoveMode, ShortcutKeyDisplayString = "Shift+Alt+F8" });
            m.Items.Add(new ToolStripMenuItem("Настройки…", null, (a, b) => ShowSettings()));
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(new ToolStripMenuItem("Выход", null, (a, b) => ExitThread()));
        }

        public void ToggleVisible()
        {
            settings.Visible = !settings.Visible; settings.Save();
            if (settings.Visible) { overlay.Redraw(); overlay.Show(); } else { overlay.ClearSignature(); overlay.Hide(); }
            SyncWatcher();
        }

        /** Где и надо ли искать плашку сигнатуры: экран текущего корабля, флажки из настроек. */
        public void SyncWatcher()
        {
            watcher.SetScreen(overlay.TargetScreen.Bounds);
            watcher.SaveCaptures = settings.SaveCaptures;
            watcher.Enabled = !settings.SignatureOff && settings.Visible;
        }

        public void SelectProfile(int i)
        {
            settings.Active = i; settings.Save();
            SyncWatcher();
            overlay.FlashProfile();
            form?.SyncFromProfile();
        }

        public void SetMove(bool on)
        {
            if (on && !settings.Visible) ToggleVisible();
            overlay.MoveMode = on;
            const uint CA = Native.MOD_SHIFT | Native.MOD_ALT;
            var nudge = new[] { (HK_LEFT, Keys.Left), (HK_RIGHT, Keys.Right), (HK_UP, Keys.Up), (HK_DOWN, Keys.Down), (HK_MORE, Keys.PageUp), (HK_LESS, Keys.PageDown) };
            // стрелки занимаем только на время перемещения, чтобы не мешать другим программам
            foreach (var (id, key) in nudge)
                if (on) Native.RegisterHotKey(keys.Handle, id, CA, (uint)key); else Native.UnregisterHotKey(keys.Handle, id);
            form?.SyncMoveButton(on);
        }

        /** Shift+Alt+клавиша из перехвата: id горячей клавиши или 0, если комбинация не наша. */
        int HookKey(Keys key)
        {
            switch (key)
            {
                case Keys.F6: return HK_TOGGLE;
                case Keys.F7: return HK_PROFILE;
                case Keys.F8: return HK_MOVE;
            }
            if (!overlay.MoveMode) return 0;
            switch (key)
            {
                case Keys.Left: return HK_LEFT;
                case Keys.Right: return HK_RIGHT;
                case Keys.Up: return HK_UP;
                case Keys.Down: return HK_DOWN;
                case Keys.PageUp: return HK_MORE;
                case Keys.PageDown: return HK_LESS;
            }
            return 0;
        }

        void OnHotkey(int id)
        {
            Native.MaskModifiers(); // чтобы Shift+Alt не переключил раскладку
            int step = Math.Max(2, overlay.TargetScreen.Bounds.Height / 216); // ~5 px на 1080p
            switch (id)
            {
                case HK_TOGGLE: ToggleVisible(); break;
                case HK_PROFILE: SelectProfile((settings.Active + 1) % Math.Max(1, settings.Profiles.Count)); break;
                case HK_MOVE: SetMove(!overlay.MoveMode); break;
                case HK_LEFT: overlay.Nudge(-step, 0); break;
                case HK_RIGHT: overlay.Nudge(step, 0); break;
                case HK_UP: overlay.Nudge(0, -step); break;
                case HK_DOWN: overlay.Nudge(0, step); break;
                case HK_MORE: settings.Current.Opacity = Math.Min(100, settings.Current.Opacity + 5); Changed(); break;
                case HK_LESS: settings.Current.Opacity = Math.Max(10, settings.Current.Opacity - 5); Changed(); break;
            }
        }

        void Changed() { settings.Save(); overlay.Redraw(); form?.SyncFromProfile(); }

        void ShowSettings()
        {
            if (form == null || form.IsDisposed)
            {
                form = new SettingsForm(settings, overlay, this);
                form.FormClosed += (a, b) => { if (overlay.MoveMode) SetMove(false); form = null; };
            }
            form.Show(); form.WindowState = FormWindowState.Normal; form.Activate();
        }

        protected override void ExitThreadCore()
        {
            tray.Visible = false; tray.Dispose();
            hook.Dispose();
            watcher.Dispose();
            keys.DestroyHandle();
            overlay.Close();
            settings.Save();
            base.ExitThreadCore();
        }
    }

    /** Невидимое окно для горячих клавиш: WM_HOTKEY и WM_APP_HOTKEY от перехвата. */
    sealed class HotkeyWindow : NativeWindow
    {
        readonly Action<int> onKey;
        public HotkeyWindow(Action<int> onKey) { this.onKey = onKey; CreateHandle(new CreateParams()); }
        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Native.WM_HOTKEY || m.Msg == Native.WM_APP_HOTKEY) onKey(m.WParam.ToInt32());
            base.WndProc(ref m);
        }
    }

    /**
     * Низкоуровневый перехват клавиатуры (WH_KEYBOARD_LL): видит Shift+Alt+F6…F8 и в активной игре.
     * Наши комбинации до игры не доходят. Действие выполняется после возврата из перехватчика,
     * чтобы Windows не сняла перехват за медленный ответ.
     */
    sealed class KeyboardHook : IDisposable
    {
        readonly Func<Keys, int> map;
        readonly IntPtr target;
        readonly Native.HookProc proc; // ссылка держит делегат от сборщика мусора
        readonly System.Collections.Generic.HashSet<int> held = new System.Collections.Generic.HashSet<int>();
        IntPtr handle;

        /** target — окно, которому уходит WM_APP_HOTKEY с id горячей клавиши. */
        public KeyboardHook(Func<Keys, int> map, IntPtr target)
        {
            this.map = map; this.target = target;
            proc = Proc;
            handle = Native.SetWindowsHookEx(Native.WH_KEYBOARD_LL, proc, Native.GetModuleHandle(null), 0);
        }

        static bool Down(int vk) => (Native.GetAsyncKeyState(vk) & 0x8000) != 0;

        IntPtr Proc(int code, IntPtr wParam, IntPtr lParam)
        {
            if (code >= 0)
            {
                int msg = wParam.ToInt32();
                int vk = System.Runtime.InteropServices.Marshal.ReadInt32(lParam);
                bool down = msg == Native.WM_KEYDOWN || msg == Native.WM_SYSKEYDOWN;
                bool up = msg == Native.WM_KEYUP || msg == Native.WM_SYSKEYUP;
                if (up && held.Remove(vk)) return (IntPtr)1;
                if (down && Down(Native.VK_SHIFT) && Down(Native.VK_MENU) && !Down(Native.VK_CONTROL)
                    && !Down(Native.VK_LWIN) && !Down(Native.VK_RWIN))
                {
                    int id = map((Keys)vk);
                    if (id != 0)
                    {
                        bool repeat = !held.Add(vk);
                        bool toggle = vk == (int)Keys.F6 || vk == (int)Keys.F7 || vk == (int)Keys.F8;
                        // переключатели — по одному разу на нажатие, стрелки и PgUp/PgDn — с автоповтором
                        if (!(repeat && toggle)) Native.PostMessage(target, Native.WM_APP_HOTKEY, (IntPtr)id, IntPtr.Zero);
                        return (IntPtr)1;
                    }
                }
            }
            return Native.CallNextHookEx(handle, code, wParam, lParam);
        }

        public void Dispose()
        {
            if (handle != IntPtr.Zero) { Native.UnhookWindowsHookEx(handle); handle = IntPtr.Zero; }
        }
    }
}
