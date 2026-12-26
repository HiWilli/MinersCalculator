using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;

namespace SCMinersOverlay
{
    /**
     * Следит за плашкой сигнатуры после импульса сканирования: ~15 раз в секунду снимает середину экрана
     * (только картинку, как скриншот) и читает число у значка-булавки. Плашка появляется с задержкой
     * и иногда лишь мелькает — поэтому снимки частые, а прочитанное держится на табло ещё 20 секунд.
     *
     * Ошибку в одном кадре отсекаем так: число принимается сразу, только если каждая цифра узнана
     * с большим запасом; иначе — когда два кадра подряд дали одно и то же.
     */
    sealed class SignatureWatcher : IDisposable
    {
        public const int PeriodMs = 66;
        const double SureMargin = 0.15;

        readonly SynchronizationContext ui;
        readonly Action<int> onValue;
        readonly Thread thread;
        readonly object gate = new object();
        Rectangle area;
        volatile bool enabled, running = true, saveCaptures;
        int candidate = -1, lastPosted = -1;
        long candidateAt, lastPostedAt, lastSavedAt;

        /** onValue вызывается в потоке интерфейса. */
        public SignatureWatcher(Action<int> onValue)
        {
            this.onValue = onValue;
            ui = SynchronizationContext.Current ?? new SynchronizationContext();
            thread = new Thread(Loop) { IsBackground = true, Name = "SignatureWatcher", Priority = ThreadPriority.BelowNormal };
            thread.Start();
        }

        public bool Enabled { get => enabled; set => enabled = value; }
        public bool SaveCaptures { get => saveCaptures; set => saveCaptures = value; }

        /** Где искать: середина экрана, где HUD показывает плашку (у Prospector — под кольцом прицела). */
        public static Rectangle SearchArea(Rectangle screen) => Rectangle.FromLTRB(
            screen.Left + (int)(screen.Width * 0.30), screen.Top + (int)(screen.Height * 0.15),
            screen.Left + (int)(screen.Width * 0.70), screen.Top + (int)(screen.Height * 0.60));

        public void SetScreen(Rectangle screen) { lock (gate) area = SearchArea(screen); }

        public static string CapturesDir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "SCMinersOverlay", "captures");

        void Loop()
        {
            Bitmap bmp = null;
            int[] px = null;
            var clock = Stopwatch.StartNew();
            while (running)
            {
                long started = clock.ElapsedMilliseconds;
                if (enabled)
                {
                    Rectangle r;
                    lock (gate) r = area;
                    try
                    {
                        if (r.Width > 0 && r.Height > 0)
                        {
                            if (bmp == null || bmp.Width != r.Width || bmp.Height != r.Height)
                            {
                                bmp?.Dispose();
                                bmp = new Bitmap(r.Width, r.Height, PixelFormat.Format32bppRgb);
                                px = new int[r.Width * r.Height];
                            }
                            using (var g = Graphics.FromImage(bmp))
                                g.CopyFromScreen(r.Left, r.Top, 0, 0, r.Size, CopyPixelOperation.SourceCopy);
                            var data = bmp.LockBits(new Rectangle(Point.Empty, bmp.Size), ImageLockMode.ReadOnly, PixelFormat.Format32bppRgb);
                            try { Marshal.Copy(data.Scan0, px, 0, px.Length); } finally { bmp.UnlockBits(data); }
                            Analyze(px, bmp, clock.ElapsedMilliseconds);
                        }
                    }
                    catch
                    {
                        // экран блокировки, UAC, смена разрешения — пропускаем и пробуем позже
                        Thread.Sleep(500);
                    }
                }
                int wait = (int)(PeriodMs - (clock.ElapsedMilliseconds - started));
                Thread.Sleep(enabled ? Math.Max(5, wait) : 250);
            }
            bmp?.Dispose();
        }

        void Analyze(int[] px, Bitmap bmp, long now)
        {
            var words = SignatureReader.Find(px, bmp.Width, bmp.Height, out bool sawPin);
            var best = words.OrderByDescending(SignatureReader.Confidence).FirstOrDefault();
            if (best == null)
            {
                if (sawPin) Save(bmp, now, "не прочитано");
                candidate = -1;
                return;
            }
            bool sure = SignatureReader.Confidence(best) >= SureMargin;
            bool twice = best.Value == candidate && now - candidateAt <= 3 * PeriodMs;
            candidate = best.Value; candidateAt = now;
            if (!sure && !twice) return;
            // одно и то же число не шлём чаще двух раз в секунду: табло лишь продлевает показ
            if (best.Value == lastPosted && now - lastPostedAt < 500) return;
            if (best.Value != lastPosted) Save(bmp, now, best.Value.ToString());
            lastPosted = best.Value; lastPostedAt = now;
            int v = best.Value;
            ui.Post(_ => onValue(v), null);
        }

        /** Снимки для проверки распознавания: не чаще раза в 3 секунды, хранятся последние 30. */
        void Save(Bitmap bmp, long now, string what)
        {
            if (!saveCaptures || now - lastSavedAt < 3000) return;
            lastSavedAt = now;
            try
            {
                Directory.CreateDirectory(CapturesDir);
                bmp.Save(Path.Combine(CapturesDir, DateTime.Now.ToString("yyyy-MM-dd_HH-mm-ss") + "_" + what + ".png"), ImageFormat.Png);
                foreach (var old in new DirectoryInfo(CapturesDir).GetFiles("*.png").OrderByDescending(f => f.CreationTimeUtc).Skip(30))
                    old.Delete();
            }
            catch { }
        }

        public void Dispose()
        {
            running = false;
            thread.Join(1000);
        }
    }
}
