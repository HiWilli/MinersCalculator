using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Linq;
using System.Windows.Forms;

namespace SCMinersOverlay
{
    /**
     * Табло поверх игры: слоёное окно с попиксельной прозрачностью, всегда сверху, не забирает фокус
     * и пропускает клики в игру. Видно и в полноэкранном режиме благодаря оптимизациям во весь экран
     * Windows 10/11; не видно только при настоящем эксклюзивном полном экране (оптимизации отключены).
     */
    sealed class OverlayWindow : Form
    {
        readonly Settings settings;
        readonly Timer topmost = new Timer { Interval = 1500 };
        readonly Timer bannerTimer = new Timer { Interval = 2500 };
        readonly Timer sigTimer = new Timer { Interval = 1000 };
        bool moveMode, banner;
        int sigValue = -1;
        DateTime sigAt;
        /** Сколько держать прочитанную сигнатуру после того, как плашка в игре пропала. */
        const int HoldSeconds = 20;
        public event Action Moved;

        public OverlayWindow(Settings s)
        {
            settings = s;
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            StartPosition = FormStartPosition.Manual;
            Text = "SC Miners Overlay";
            // Игра тоже держит «поверх всех»: периодически поднимаем табло обратно, не трогая фокус.
            topmost.Tick += (a, b) => { if (Visible) Native.SetWindowPos(Handle, Native.HWND_TOPMOST, 0, 0, 0, 0, Native.SWP_NOMOVE | Native.SWP_NOSIZE | Native.SWP_NOACTIVATE | Native.SWP_NOOWNERZORDER); };
            topmost.Start();
            bannerTimer.Tick += (a, b) => { bannerTimer.Stop(); banner = false; Redraw(); };
            sigTimer.Tick += (a, b) =>
            {
                if (sigValue >= 0 && (DateTime.Now - sigAt).TotalSeconds <= HoldSeconds) return;
                sigTimer.Stop(); sigValue = -1; Redraw();
            };
        }

        /** Сигнатура, прочитанная с экрана после скана: строка над таблицей и подсветка ячеек. */
        public void ShowSignature(int value)
        {
            bool changed = value != sigValue;
            sigValue = value; sigAt = DateTime.Now;
            sigTimer.Start();
            if (!changed) return;
            Redraw();
            if (!settings.SoundOff && HitsBoard(value)) Chime.Play();
        }

        /** Сигнатура — одна из руд на табло (с учётом размера скоплений, если он включён). */
        bool HitsBoard(int value)
        {
            bool limit = !settings.ClusterLimitOff;
            var rows = OreData.Rows(settings.Ores, settings.Salvage, settings.Russian, limit);
            return OreData.MatchSignature(value, settings.Russian, limit)
                .Any(m => rows.Any(r => r.Base == m.Base && m.Count <= r.MaxRocks));
        }

        public void ClearSignature() { if (sigValue < 0) return; sigTimer.Stop(); sigValue = -1; Redraw(); }

        protected override bool ShowWithoutActivation => true;

        protected override CreateParams CreateParams
        {
            get
            {
                var cp = base.CreateParams;
                cp.ExStyle |= Native.WS_EX_LAYERED | Native.WS_EX_TRANSPARENT | Native.WS_EX_TOPMOST | Native.WS_EX_NOACTIVATE | Native.WS_EX_TOOLWINDOW;
                return cp;
            }
        }

        public bool MoveMode
        {
            get => moveMode;
            set
            {
                moveMode = value;
                int ex = Native.GetWindowLong(Handle, Native.GWL_EXSTYLE);
                ex = value ? ex & ~Native.WS_EX_TRANSPARENT : ex | Native.WS_EX_TRANSPARENT;
                Native.SetWindowLong(Handle, Native.GWL_EXSTYLE, ex);
                Redraw();
            }
        }

        /** Коротко показать название профиля после переключения корабля. */
        public void FlashProfile() { banner = true; bannerTimer.Stop(); bannerTimer.Start(); Redraw(); }

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Native.WM_MOUSEACTIVATE) { m.Result = (IntPtr)Native.MA_NOACTIVATE; return; }
            if (m.Msg == Native.WM_NCHITTEST && moveMode) { m.Result = (IntPtr)Native.HTCAPTION; return; }
            base.WndProc(ref m);
            if (m.Msg == Native.WM_EXITSIZEMOVE) SavePosition();
        }

        public Screen TargetScreen
        {
            get
            {
                var p = settings.Current;
                return Screen.AllScreens.FirstOrDefault(s => s.DeviceName == p.Monitor) ?? Screen.PrimaryScreen;
            }
        }

        void SavePosition()
        {
            var p = settings.Current;
            var scr = Screen.FromPoint(new Point(Left + 4, Top + 4));
            p.Monitor = scr.DeviceName;
            p.X = Math.Round((double)(Left - scr.Bounds.Left) / scr.Bounds.Width, 4);
            p.Y = Math.Round((double)(Top - scr.Bounds.Top) / scr.Bounds.Height, 4);
            settings.Save();
            Moved?.Invoke();
        }

        /** Сдвиг горячими клавишами — без выхода из игры и без мыши. */
        public void Nudge(int dx, int dy)
        {
            var p = settings.Current; var b = TargetScreen.Bounds;
            p.X = Math.Max(0, Math.Min(0.98, p.X + (double)dx / b.Width));
            p.Y = Math.Max(0, Math.Min(0.98, p.Y + (double)dy / b.Height));
            settings.Save();
            Redraw();
            Moved?.Invoke();
        }

        // ------------------------------ Отрисовка ------------------------------

        static readonly Color Panel = Color.FromArgb(0x0E, 0x14, 0x1E);
        static readonly Color Muted = Color.FromArgb(0xB9, 0xC8, 0xDC);
        static readonly Color Frame = Color.FromArgb(0x7F, 0xE3, 0xE8);
        static readonly Color Lavender = Color.FromArgb(0xAF, 0xA3, 0xD6);
        static readonly Color Hit = Color.FromArgb(0xFF, 0xE6, 0x6B);

        static string Num(int v) => v.ToString("#,0", System.Globalization.CultureInfo.InvariantCulture).Replace(',', ' ');

        public void Redraw()
        {
            if (!IsHandleCreated) CreateHandle();
            var p = settings.Current;
            var scr = TargetScreen.Bounds;
            using (var bmp = Render(p, scr.Height))
            {
                var pos = new Point(scr.Left + (int)Math.Round(p.X * scr.Width), scr.Top + (int)Math.Round(p.Y * scr.Height));
                // не даём табло уехать за край экрана
                pos.X = Math.Max(scr.Left, Math.Min(pos.X, scr.Right - bmp.Width));
                pos.Y = Math.Max(scr.Top, Math.Min(pos.Y, scr.Bottom - bmp.Height));
                Bounds = new Rectangle(pos, bmp.Size);
                Native.Present(Handle, bmp, pos, (byte)Math.Round(255 * Clamp(p.Opacity, 10, 100) / 100.0));
            }
        }

        /** Ячейка «база × n»; пусто, если столько камней в скоплении этой руды не бывает. */
        static string Cell(BoardRow r, int n) => n <= r.MaxRocks ? (r.Base * n).ToString() : "";

        static int Clamp(int v, int lo, int hi) => Math.Max(lo, Math.Min(hi, v));

        Bitmap Render(Profile p, int screenH)
        {
            bool limit = !settings.ClusterLimitOff;
            var rows = OreData.Rows(settings.Ores, settings.Salvage, settings.Russian, limit);
            int rocks = Clamp(p.Rocks, 1, 10);
            // Лишние столбцы не нужны: только квантаниум — только ×1 и ×2
            if (limit && rows.Count > 0) rocks = Math.Min(rocks, rows.Max(r => r.MaxRocks));
            float px = screenH / 80f * Clamp(p.Scale, 40, 300) / 100f; // ~13,5 px на 1080p при 100%
            string title = moveMode ? $"{p.Name} · перемещение: мышь или Shift+Alt+стрелки, F8 — готово" : banner ? p.Name : null;

            // Прочитанная сигнатура: что это за руда и сколько камней
            string sigLine = null;
            var hits = new HashSet<(int, int)>();
            if (sigValue >= 0)
            {
                var matches = OreData.MatchSignature(sigValue, settings.Russian, limit);
                sigLine = matches.Count == 0 ? $"◎ {Num(sigValue)} — нет в справочнике"
                    : $"◎ {Num(sigValue)} → " + string.Join("  ·  ", matches.Take(3).Select(m => $"{m.Names} ×{m.Count}")) + (matches.Count > 3 ? "  …" : "");
                foreach (var m in matches) hits.Add((m.Base, m.Count));
            }

            // Таблица ячеек: [строка][столбец]; hit — совпала с прочитанной сигнатурой
            var cells = new List<List<(string text, Color color, bool head, bool hit)>>();
            if (rows.Count == 0)
                cells.Add(new List<(string, Color, bool, bool)> { ("Руды не выбраны: значок в трее → Настройки", Muted, false, false) });
            else if (!p.Transposed)
            {
                var head = new List<(string, Color, bool, bool)> { ("", Muted, true, false) };
                for (int n = 1; n <= rocks; n++) head.Add(("×" + n, Muted, true, false));
                cells.Add(head);
                foreach (var r in rows)
                {
                    var line = new List<(string, Color, bool, bool)> { (r.Name, r.Color, true, false) };
                    for (int n = 1; n <= rocks; n++) line.Add((Cell(r, n), r.Color, false, hits.Contains((r.Base, n))));
                    cells.Add(line);
                }
            }
            else
            {
                var head = new List<(string, Color, bool, bool)> { ("", Muted, true, false) };
                head.AddRange(rows.Select(r => (r.Name, r.Color, true, false)));
                cells.Add(head);
                for (int n = 1; n <= rocks; n++)
                {
                    var line = new List<(string, Color, bool, bool)> { ("×" + n, Muted, true, false) };
                    line.AddRange(rows.Select(r => (Cell(r, n), r.Color, false, hits.Contains((r.Base, n)))));
                    cells.Add(line);
                }
            }

            using (var fNum = new Font("Segoe UI", px, FontStyle.Bold, GraphicsUnit.Pixel))
            using (var fHead = new Font("Segoe UI", px * 0.86f, FontStyle.Bold, GraphicsUnit.Pixel))
            using (var fTitle = new Font("Segoe UI", px * 0.8f, FontStyle.Bold, GraphicsUnit.Pixel))
            using (var measure = new Bitmap(1, 1))
            using (var mg = Graphics.FromImage(measure))
            {
                var fmt = StringFormat.GenericTypographic;
                int cols = cells.Max(r => r.Count);
                var colW = new float[cols];
                foreach (var r in cells)
                    for (int c = 0; c < r.Count; c++)
                        colW[c] = Math.Max(colW[c], mg.MeasureString(r[c].text, r[c].head ? fHead : fNum, 2000, fmt).Width);
                float gap = px * 0.9f, pad = px * 0.6f, rowH = px * 1.45f;
                float titleH = title != null ? px * 1.3f : 0;
                float sigH = sigLine != null ? px * 1.45f : 0;
                float w = pad * 2 + colW.Sum() + gap * (cols - 1);
                if (title != null) w = Math.Max(w, pad * 2 + mg.MeasureString(title, fTitle, 4000, fmt).Width);
                if (sigLine != null) w = Math.Max(w, pad * 2 + mg.MeasureString(sigLine, fNum, 4000, fmt).Width);
                float h = pad * 2 + titleH + sigH + rowH * cells.Count;

                var bmp = new Bitmap((int)Math.Ceiling(w), (int)Math.Ceiling(h), System.Drawing.Imaging.PixelFormat.Format32bppArgb);
                using (var g = Graphics.FromImage(bmp))
                {
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    // На прозрачном фоне ClearType даёт цветную кайму — только серое сглаживание.
                    g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
                    g.Clear(Color.Transparent);
                    int bgA = (int)Math.Round(255 * Clamp(p.Background, 0, 100) / 100.0);
                    if (moveMode) bgA = Math.Max(bgA, 150);
                    using (var bg = new SolidBrush(Color.FromArgb(bgA, Panel))) g.FillRectangle(bg, 0, 0, bmp.Width, bmp.Height);
                    if (moveMode)
                        using (var pen = new Pen(Frame, Math.Max(2, px / 6))) g.DrawRectangle(pen, 1, 1, bmp.Width - 3, bmp.Height - 3);

                    if (title != null) Shadowed(g, title, fTitle, Lavender, pad, pad, fmt, px);
                    if (sigLine != null) Shadowed(g, sigLine, fNum, Hit, pad, pad + titleH + (sigH - fNum.GetHeight(g)) / 2, fmt, px);
                    float y = pad + titleH + sigH;
                    foreach (var r in cells)
                    {
                        float x = pad;
                        for (int c = 0; c < r.Count; c++)
                        {
                            var f = r[c].head ? fHead : fNum;
                            float tw = mg.MeasureString(r[c].text, f, 2000, fmt).Width;
                            // имена — влево, числа — вправо (разряды стоят друг под другом)
                            float tx = c == 0 || (p.Transposed && cells.IndexOf(r) == 0) ? x : x + colW[c] - tw;
                            float ty = y + (rowH - f.GetHeight(g)) / 2;
                            if (r[c].hit)
                            {
                                float m = gap * 0.4f;
                                var cell = new RectangleF(x - m, y + rowH * 0.06f, colW[c] + 2 * m, rowH * 0.88f);
                                using (var fill = new SolidBrush(Color.FromArgb(70, Hit))) g.FillRectangle(fill, cell);
                                using (var pen = new Pen(Hit, Math.Max(1.5f, px / 8))) g.DrawRectangle(pen, cell.X, cell.Y, cell.Width, cell.Height);
                            }
                            Shadowed(g, r[c].text, f, r[c].hit ? Hit : r[c].color, tx, ty, fmt, px);
                            x += colW[c] + gap;
                        }
                        y += rowH;
                    }
                }
                return bmp;
            }
        }

        /** Текст с тёмной обводкой: читается и на ярком небе, и на тёмном астероиде при прозрачной подложке. */
        static void Shadowed(Graphics g, string s, Font f, Color c, float x, float y, StringFormat fmt, float px)
        {
            float o = Math.Max(1f, px / 12f);
            using (var sh = new SolidBrush(Color.FromArgb(200, 0, 0, 0)))
                foreach (var (dx, dy) in new[] { (-o, 0f), (o, 0f), (0f, -o), (0f, o), (o, o) })
                    g.DrawString(s, f, sh, x + dx, y + dy, fmt);
            using (var b = new SolidBrush(c)) g.DrawString(s, f, b, x, y, fmt);
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing) { topmost.Dispose(); bannerTimer.Dispose(); sigTimer.Dispose(); }
            base.Dispose(disposing);
        }
    }
}
