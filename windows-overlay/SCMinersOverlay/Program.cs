using System;
using System.Drawing;
using System.Linq;
using System.Threading;
using System.Windows.Forms;

namespace SCMinersOverlay
{
    static class Program
    {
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
        SettingsForm form;

        public OverlayApp()
        {
            bool firstRun = !System.IO.File.Exists(Settings.PathForCheck);
            settings = Settings.Load();
            overlay = new OverlayWindow(settings);
            overlay.Moved += () => form?.SyncFromProfile();
            overlay.Redraw();
            if (settings.Visible) overlay.Show();

            // F6–F8, а не F9: Ctrl+Alt+F9 уже занят оверлеем Escobarium — обе программы работают вместе.
            keys = new HotkeyWindow(OnHotkey);
            const uint CA = Native.MOD_CONTROL | Native.MOD_ALT | Native.MOD_NOREPEAT;
            var failed = new[] { (HK_TOGGLE, Keys.F6), (HK_PROFILE, Keys.F7), (HK_MOVE, Keys.F8) }
                .Where(k => !Native.RegisterHotKey(keys.Handle, k.Item1, CA, (uint)k.Item2)).Select(k => "Ctrl+Alt+" + k.Item2).ToList();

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
            m.Items.Add(new ToolStripMenuItem("Показывать табло", null, (a, b) => ToggleVisible()) { Checked = settings.Visible, ShortcutKeyDisplayString = "Ctrl+Alt+F6" });
            var ships = new ToolStripMenuItem("Корабль") { ShortcutKeyDisplayString = "Ctrl+Alt+F7" };
            for (int i = 0; i < settings.Profiles.Count; i++)
            {
                int k = i;
                ships.DropDownItems.Add(new ToolStripMenuItem(settings.Profiles[i].Name, null, (a, b) => SelectProfile(k)) { Checked = i == settings.Active });
            }
            m.Items.Add(ships);
            m.Items.Add(new ToolStripMenuItem("Переместить табло", null, (a, b) => SetMove(!overlay.MoveMode)) { Checked = overlay.MoveMode, ShortcutKeyDisplayString = "Ctrl+Alt+F8" });
            m.Items.Add(new ToolStripMenuItem("Настройки…", null, (a, b) => ShowSettings()));
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(new ToolStripMenuItem("Выход", null, (a, b) => ExitThread()));
        }

        public void ToggleVisible()
        {
            settings.Visible = !settings.Visible; settings.Save();
            if (settings.Visible) { overlay.Redraw(); overlay.Show(); } else overlay.Hide();
        }

        public void SelectProfile(int i)
        {
            settings.Active = i; settings.Save();
            overlay.FlashProfile();
            form?.SyncFromProfile();
        }

        public void SetMove(bool on)
        {
            if (on && !settings.Visible) ToggleVisible();
            overlay.MoveMode = on;
            const uint CA = Native.MOD_CONTROL | Native.MOD_ALT;
            var nudge = new[] { (HK_LEFT, Keys.Left), (HK_RIGHT, Keys.Right), (HK_UP, Keys.Up), (HK_DOWN, Keys.Down), (HK_MORE, Keys.PageUp), (HK_LESS, Keys.PageDown) };
            // стрелки занимаем только на время перемещения, чтобы не мешать другим программам
            foreach (var (id, key) in nudge)
                if (on) Native.RegisterHotKey(keys.Handle, id, CA, (uint)key); else Native.UnregisterHotKey(keys.Handle, id);
            form?.SyncMoveButton(on);
        }

        void OnHotkey(int id)
        {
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
            keys.DestroyHandle();
            overlay.Close();
            settings.Save();
            base.ExitThreadCore();
        }
    }

    /** Невидимое окно для сообщений WM_HOTKEY. */
    sealed class HotkeyWindow : NativeWindow
    {
        readonly Action<int> onKey;
        public HotkeyWindow(Action<int> onKey) { this.onKey = onKey; CreateHandle(new CreateParams()); }
        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Native.WM_HOTKEY) onKey(m.WParam.ToInt32());
            base.WndProc(ref m);
        }
    }
}
