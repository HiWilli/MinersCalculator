using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Windows.Forms;
using Microsoft.Win32;

namespace SCMinersOverlay
{
    /** Настройки: набор руд (код с телефона или список с поиском) и профили кораблей с положением табло. */
    sealed class SettingsForm : Form
    {
        static readonly Color Bg = Color.FromArgb(0x0E, 0x14, 0x1E), PanelC = Color.FromArgb(0x18, 0x21, 0x2E),
            TextC = Color.FromArgb(0xE7, 0xEE, 0xF7), MutedC = Color.FromArgb(0xB9, 0xC8, 0xDC), Accent = Color.FromArgb(0x7F, 0xE3, 0xE8),
            Lav = Color.FromArgb(0xAF, 0xA3, 0xD6), Bad = Color.FromArgb(0xF2, 0x8C, 0x9A);

        readonly Settings s;
        readonly OverlayWindow overlay;
        readonly OverlayApp app;
        readonly TextBox codeBox = new TextBox(), search = new TextBox(), myCode = new TextBox { ReadOnly = true };
        readonly Label codeStatus = new Label { AutoSize = true };
        readonly CheckedListBox list = new CheckedListBox { CheckOnClick = true, IntegralHeight = false };
        readonly CheckBox salvage = new CheckBox { Text = "Сальваж (обломки кораблей)" }, russian = new CheckBox { Text = "Русские названия руд" },
            transposed = new CheckBox { Text = "Руды столбцами" }, autostart = new CheckBox { Text = "Запускать вместе с Windows" },
            readSig = new CheckBox { Text = "Распознавать сигнатуру после скана (Tab)" }, saveCaps = new CheckBox { Text = "Сохранять снимки распознавания" },
            sound = new CheckBox { Text = "Звук, если это руда с табло" },
            clusters = new CheckBox { Text = "Учитывать размер скоплений" };
        readonly ComboBox profiles = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList }, monitors = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList };
        readonly Button move = new Button();
        readonly Dictionary<string, (TrackBar bar, Label val)> sliders = new Dictionary<string, (TrackBar, Label)>();
        List<Ore> shown = new List<Ore>();
        bool syncing;

        public SettingsForm(Settings settings, OverlayWindow overlay, OverlayApp app)
        {
            s = settings; this.overlay = overlay; this.app = app;
            SuspendLayout();
            AutoScaleDimensions = new SizeF(96F, 96F);
            AutoScaleMode = AutoScaleMode.Dpi;
            Text = "SC Miners Overlay " + Program.Version + " — настройки";
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            BackColor = Bg; ForeColor = TextC;
            Font = new Font("Segoe UI", 9.5f);
            ClientSize = new Size(820, 720);
            MinimumSize = new Size(760, 640);
            StartPosition = FormStartPosition.CenterScreen;

            var root = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, Padding = new Padding(10) };
            root.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            root.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            root.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
            root.Controls.Add(OresPanel(), 0, 0);
            root.Controls.Add(ProfilePanel(), 1, 0);
            Controls.Add(root);
            ResumeLayout(false);

            SyncFromProfile(reloadList: true);
            FillList();
        }

        // ---------------------------- Руды ----------------------------

        Control OresPanel()
        {
            var t = Column("РУДЫ НА ТАБЛО");
            t.Controls.Add(Hint("Код с телефона: вкладка «Сигнатуры» в SC Miners Calculator (Android или iPhone)."));
            var codeRow = Row();
            codeBox.Width = 150; codeBox.CharacterCasing = CharacterCasing.Upper; codeBox.Font = new Font("Consolas", 12f, FontStyle.Bold);
            Style(codeBox);
            codeBox.KeyDown += (a, e) => { if (e.KeyCode == Keys.Enter) { ApplyCode(); e.SuppressKeyPress = true; } };
            var apply = Btn("Применить", (a, b) => ApplyCode());
            codeRow.Controls.AddRange(new Control[] { codeBox, apply });
            t.Controls.Add(codeRow);
            t.Controls.Add(codeStatus);

            t.Controls.Add(Hint("Или отметьте вручную. Поиск — по-русски, по-английски или как слышится («айрон», «квантаниум»):"));
            Style(search); search.Dock = DockStyle.Fill;
            search.TextChanged += (a, b) => FillList();
            t.Controls.Add(search);
            Style(list); list.Dock = DockStyle.Fill;
            list.ItemCheck += (a, e) =>
            {
                if (syncing) return;
                var id = shown[e.Index].Id;
                s.Ores.Remove(id);
                if (e.NewValue == CheckState.Checked) s.Ores.Add(id);
                BeginInvoke((Action)OresChanged); // ItemCheck приходит до смены отметки
            };
            t.Controls.Add(list);

            var bottom = Row();
            bottom.Controls.Add(Btn("Снять все", (a, b) => { s.Ores.Clear(); FillList(); OresChanged(); }));
            t.Controls.Add(bottom);
            salvage.Checked = s.Salvage; russian.Checked = s.Russian;
            salvage.CheckedChanged += (a, b) => { s.Salvage = salvage.Checked; Apply(); };
            russian.CheckedChanged += (a, b) => { s.Russian = russian.Checked; Apply(); };
            clusters.Checked = !s.ClusterLimitOff;
            clusters.CheckedChanged += (a, b) => { s.ClusterLimitOff = !clusters.Checked; Apply(); };
            foreach (var c in new[] { salvage, russian, clusters }) { c.AutoSize = true; t.Controls.Add(c); }
            t.Controls.Add(Hint("Больше камней в скоплении в 5.0 не бывает: легендарные (Quantainium) — до 2, эпические — до 3, " +
                "редкие — до 4, необычные — до 5, обычные — до 6 (cryon.rocks). Лишние «×N» на табло пусты."));

            var mine = Row();
            mine.Controls.Add(new Label { Text = "Код этого набора:", AutoSize = true, ForeColor = MutedC, Margin = new Padding(0, 6, 4, 0) });
            Style(myCode); myCode.Width = 130; myCode.Font = new Font("Consolas", 11f, FontStyle.Bold); myCode.ForeColor = Lav;
            mine.Controls.Add(myCode);
            t.Controls.Add(mine);

            readSig.Checked = !s.SignatureOff; saveCaps.Checked = s.SaveCaptures;
            readSig.CheckedChanged += (a, b) => { s.SignatureOff = !readSig.Checked; if (!readSig.Checked) overlay.ClearSignature(); Apply(); };
            saveCaps.CheckedChanged += (a, b) => { s.SaveCaptures = saveCaps.Checked; Apply(); };
            readSig.AutoSize = true; t.Controls.Add(readSig);
            t.Controls.Add(Hint("Оверлей 15 раз в секунду смотрит на середину экрана и читает число у значка-булавки. " +
                "Совпавшая руда подсвечивается на табло 20 секунд. Не ставьте табло на место этой плашки."));
            var caps = Row();
            saveCaps.AutoSize = true; caps.Controls.Add(saveCaps);
            caps.Controls.Add(Btn("Папка", (a, b) =>
            {
                System.IO.Directory.CreateDirectory(SignatureWatcher.CapturesDir);
                System.Diagnostics.Process.Start("explorer.exe", SignatureWatcher.CapturesDir);
            }));
            t.Controls.Add(caps);

            sound.Checked = !s.SoundOff;
            sound.CheckedChanged += (a, b) => { s.SoundOff = !sound.Checked; Apply(); };
            var snd = Row();
            sound.AutoSize = true; snd.Controls.Add(sound);
            snd.Controls.Add(Btn("Послушать", (a, b) => Chime.Play()));
            t.Controls.Add(snd);
            return Finish(t, list);
        }

        void ApplyCode()
        {
            var ids = OreCode.Decode(codeBox.Text);
            if (ids == null)
            {
                codeStatus.ForeColor = Bad;
                codeStatus.Text = "Код не распознан: проверьте 9 символов (вид «3K7-M00-QF2»).";
                return;
            }
            s.Ores = ids;
            codeStatus.ForeColor = Accent;
            codeStatus.Text = ids.Count == 0 ? "Код пустой: руды не выбраны." : "Загружено руд: " + ids.Count;
            search.Text = "";
            FillList();
            OresChanged();
        }

        void FillList()
        {
            syncing = true;
            list.BeginUpdate();
            list.Items.Clear();
            shown = OreData.Ores.Where(o => o.Signature > 0 && OreData.Matches(o, search.Text))
                .OrderByDescending(o => s.Ores.Contains(o.Id)).ThenBy(o => o.Signature).ToList();
            foreach (var o in shown)
                list.Items.Add($"{o.Name}  ·  {o.RuName}  ·  {o.Signature}", s.Ores.Contains(o.Id));
            list.EndUpdate();
            syncing = false;
        }

        void OresChanged()
        {
            myCode.Text = OreCode.Encode(s.Ores);
            Apply();
        }

        // ---------------------------- Корабль и положение ----------------------------

        Control ProfilePanel()
        {
            var t = Column("КОРАБЛЬ И ПОЛОЖЕНИЕ");
            t.Controls.Add(Hint("У каждого корабля своё удобное место для табло. Переключение в игре — Shift+Alt+F7."));
            var pr = Row();
            Style(profiles); profiles.Width = 170;
            profiles.SelectedIndexChanged += (a, b) => { if (!syncing && profiles.SelectedIndex >= 0) app.SelectProfile(profiles.SelectedIndex); };
            pr.Controls.Add(profiles);
            pr.Controls.Add(Btn("Новый", (a, b) => NewProfile()));
            pr.Controls.Add(Btn("Имя", (a, b) => RenameProfile()));
            pr.Controls.Add(Btn("Удалить", (a, b) => DeleteProfile()));
            t.Controls.Add(pr);

            var mr = Row();
            mr.Controls.Add(new Label { Text = "Монитор:", AutoSize = true, Margin = new Padding(0, 6, 4, 0) });
            Style(monitors); monitors.Width = 260;
            monitors.SelectedIndexChanged += (a, b) =>
            {
                if (syncing || monitors.SelectedIndex < 0) return;
                s.Current.Monitor = Screen.AllScreens[monitors.SelectedIndex].DeviceName; Apply();
            };
            mr.Controls.Add(monitors);
            t.Controls.Add(mr);

            AddSlider(t, "scale", "Размер, %", 40, 300, p => p.Scale, (p, v) => p.Scale = v);
            AddSlider(t, "bg", "Подложка, %", 0, 100, p => p.Background, (p, v) => p.Background = v);
            AddSlider(t, "opacity", "Видимость табло, %", 10, 100, p => p.Opacity, (p, v) => p.Opacity = v);
            AddSlider(t, "rocks", "Камней (столбцы ×1…×N)", 1, 10, p => p.Rocks, (p, v) => p.Rocks = v);
            AddSlider(t, "x", "По горизонтали, %", 0, 98, p => (int)Math.Round(p.X * 100), (p, v) => p.X = v / 100.0);
            AddSlider(t, "y", "По вертикали, %", 0, 98, p => (int)Math.Round(p.Y * 100), (p, v) => p.Y = v / 100.0);

            transposed.AutoSize = true;
            transposed.CheckedChanged += (a, b) => { if (!syncing) { s.Current.Transposed = transposed.Checked; Apply(); } };
            t.Controls.Add(transposed);

            move.AutoSize = true; StyleBtn(move);
            move.Click += (a, b) => app.SetMove(!overlay.MoveMode);
            SyncMoveButton(false);
            t.Controls.Add(move);

            t.Controls.Add(Hint("В игре: Shift+Alt+F6 — показать/скрыть, Shift+Alt+F7 — следующий корабль, Shift+Alt+F8 — перемещение " +
                "(стрелки с Shift+Alt двигают табло, PgUp/PgDn с Shift+Alt — видимость).\n" +
                "Если табло не видно поверх игры: в свойствах StarCitizen.exe → «Совместимость» снимите «Отключить оптимизацию во весь экран» или включите Borderless."));

            autostart.AutoSize = true;
            autostart.Checked = AutostartEnabled;
            autostart.CheckedChanged += (a, b) => AutostartEnabled = autostart.Checked;
            t.Controls.Add(autostart);
            t.Controls.Add(new Label { Text = "Фанатский проект, не связан с Cloud Imperium Games. Сигнатуры: scminer.rocks, патч 5.0.", AutoSize = true, ForeColor = MutedC, Anchor = AnchorStyles.Bottom | AnchorStyles.Left });
            return Finish(t, t.Controls[t.Controls.Count - 1]);
        }

        void AddSlider(TableLayoutPanel t, string key, string title, int min, int max, Func<Profile, int> get, Action<Profile, int> set)
        {
            var head = Row();
            var val = new Label { AutoSize = true, ForeColor = Accent, Font = new Font(Font, FontStyle.Bold), Margin = new Padding(6, 0, 0, 0) };
            head.Controls.Add(new Label { Text = title, AutoSize = true, Margin = new Padding(0) });
            head.Controls.Add(val);
            t.Controls.Add(head);
            var bar = new TrackBar { Minimum = min, Maximum = max, TickStyle = TickStyle.None, Dock = DockStyle.Fill, AutoSize = false, Height = 28, BackColor = Bg };
            bar.ValueChanged += (a, b) =>
            {
                val.Text = bar.Value.ToString();
                if (!syncing) { set(s.Current, bar.Value); Apply(); }
            };
            bar.Tag = get;
            t.Controls.Add(bar);
            sliders[key] = (bar, val);
        }

        /** Обновить поля из текущего профиля (после переключения корабля или перетаскивания табло). */
        public void SyncFromProfile(bool reloadList = false)
        {
            syncing = true;
            var p = s.Current;
            if (reloadList)
            {
                profiles.Items.Clear();
                foreach (var x in s.Profiles) profiles.Items.Add(x.Name);
                monitors.Items.Clear();
                var all = Screen.AllScreens;
                for (int i = 0; i < all.Length; i++)
                    monitors.Items.Add($"{i + 1}: {all[i].Bounds.Width}×{all[i].Bounds.Height}" + (all[i].Primary ? " (основной)" : ""));
            }
            profiles.SelectedIndex = s.Active;
            var idx = Array.FindIndex(Screen.AllScreens, x => x.DeviceName == p.Monitor);
            monitors.SelectedIndex = idx >= 0 ? idx : Array.FindIndex(Screen.AllScreens, x => x.Primary);
            foreach (var (bar, val) in sliders.Values)
            {
                var v = ((Func<Profile, int>)bar.Tag)(p);
                bar.Value = Math.Max(bar.Minimum, Math.Min(bar.Maximum, v));
                val.Text = bar.Value.ToString();
            }
            transposed.Checked = p.Transposed;
            myCode.Text = OreCode.Encode(s.Ores);
            syncing = false;
        }

        public void SyncMoveButton(bool on)
        {
            move.Text = on ? "Готово — зафиксировать табло" : "Переместить табло мышью";
            move.ForeColor = on ? Bg : TextC;
            move.BackColor = on ? Accent : PanelC;
        }

        void Apply() { s.Save(); overlay.Redraw(); app.SyncWatcher(); }

        void NewProfile()
        {
            var name = Prompt("Новый корабль", "Название (например, «MOLE — бортовой стрелок»):", "");
            if (string.IsNullOrWhiteSpace(name)) return;
            s.Profiles.Add(s.Current.Copy(name.Trim()));
            s.Save();
            SyncFromProfile(reloadList: true);
            app.SelectProfile(s.Profiles.Count - 1);
        }

        void RenameProfile()
        {
            var name = Prompt("Переименовать", "Название корабля:", s.Current.Name);
            if (string.IsNullOrWhiteSpace(name)) return;
            s.Current.Name = name.Trim(); s.Save();
            SyncFromProfile(reloadList: true);
        }

        void DeleteProfile()
        {
            if (s.Profiles.Count <= 1) return;
            if (MessageBox.Show(this, $"Удалить профиль «{s.Current.Name}»?", Text, MessageBoxButtons.YesNo) != DialogResult.Yes) return;
            s.Profiles.RemoveAt(s.Active);
            s.Active = Math.Max(0, s.Active - 1);
            s.Save();
            SyncFromProfile(reloadList: true);
            app.SelectProfile(s.Active);
        }

        static string Prompt(string title, string text, string value)
        {
            using (var f = new Form { Text = title, FormBorderStyle = FormBorderStyle.FixedDialog, MinimizeBox = false, MaximizeBox = false, StartPosition = FormStartPosition.CenterParent, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, Padding = new Padding(10), BackColor = Bg, ForeColor = TextC, Font = new Font("Segoe UI", 9.5f) })
            {
                var t = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, AutoSize = true, Dock = DockStyle.Fill };
                var box = new TextBox { Text = value, Width = 320 }; Style(box);
                var ok = new Button { Text = "OK", DialogResult = DialogResult.OK, AutoSize = true }; StyleBtn(ok);
                t.Controls.AddRange(new Control[] { new Label { Text = text, AutoSize = true }, box, ok });
                f.Controls.Add(t); f.AcceptButton = ok;
                return f.ShowDialog() == DialogResult.OK ? box.Text : null;
            }
        }

        // ---------------------------- Автозапуск ----------------------------

        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run", RunName = "SCMinersOverlay";

        static bool AutostartEnabled
        {
            get { using (var k = Registry.CurrentUser.OpenSubKey(RunKey)) return k?.GetValue(RunName) != null; }
            set
            {
                using (var k = Registry.CurrentUser.CreateSubKey(RunKey))
                    if (value) k.SetValue(RunName, "\"" + Application.ExecutablePath + "\""); else k.DeleteValue(RunName, false);
            }
        }

        // ---------------------------- Оформление ----------------------------

        protected override void OnFormClosing(FormClosingEventArgs e) { s.Save(); base.OnFormClosing(e); }

        static TableLayoutPanel Column(string title)
        {
            var t = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, AutoScroll = true, Padding = new Padding(10), BackColor = PanelC };
            t.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            t.Controls.Add(new Label { Text = title, AutoSize = true, ForeColor = Lav, Font = new Font("Segoe UI", 10f, FontStyle.Bold), Margin = new Padding(0, 0, 0, 6) });
            return t;
        }

        /** Все строки по содержимому, одна (список руд или подпись внизу) забирает свободную высоту. */
        static Control Finish(TableLayoutPanel t, Control stretch)
        {
            t.RowCount = t.Controls.Count;
            t.RowStyles.Clear();
            for (int i = 0; i < t.RowCount; i++)
                t.RowStyles.Add(t.Controls[i] == stretch ? new RowStyle(SizeType.Percent, 100) : new RowStyle(SizeType.AutoSize));
            t.Margin = new Padding(4);
            return t;
        }

        static FlowLayoutPanel Row() => new FlowLayoutPanel { AutoSize = true, WrapContents = false, Margin = new Padding(0, 2, 0, 2), Dock = DockStyle.Fill };

        static Label Hint(string text) => new Label { Text = text, AutoSize = true, MaximumSize = new Size(380, 0), ForeColor = MutedC, Margin = new Padding(0, 4, 0, 4) };

        static void Style(Control c) { c.BackColor = Bg; c.ForeColor = TextC; if (c is TextBox tb) tb.BorderStyle = BorderStyle.FixedSingle; if (c is ListBox lb) lb.BorderStyle = BorderStyle.FixedSingle; }

        static void StyleBtn(Button b) { b.FlatStyle = FlatStyle.Flat; b.FlatAppearance.BorderColor = Accent; b.BackColor = PanelC; b.ForeColor = TextC; b.Padding = new Padding(4, 0, 4, 0); }

        static Button Btn(string text, EventHandler click) { var b = new Button { Text = text, AutoSize = true }; StyleBtn(b); b.Click += click; return b; }
    }
}
