using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using SCMinersOverlay;
using SixLabors.ImageSharp;
using SixLabors.ImageSharp.PixelFormats;

/**
 * Образцы цифр для SignatureReader по скриншотам игры.
 *
 *   dotnet run --project windows-overlay/SignatureTrainer -- <папка со скриншотами> [--write]
 *
 * Имя файла — число на плашке: «8000.jpg», «17200 v2.png». Перед числом можно указать корабль:
 * «Hyun_17140.png», «Golem_19200.png», «Mole_7080.png», «Prospector_3400.png» — у каждого свой HUD
 * (цвет булавки и шрифт), без имени корабля считается Prospector. Скриншот сигнатур корабля (ИК, ЭМ, сечение) —
 * три числа слева направо: «Golem_3867_11531_5949.png» или «7999 41023 20750 корабль.jpg».
 * Без --write утилита только проверяет: каждый скриншот читается образцами, снятыми с остальных.
 * С --write перезаписывает SignatureTemplates.g.cs.
 */
static class Trainer
{
    static readonly CultureInfo Inv = CultureInfo.InvariantCulture;

    /** Середина экрана — та же область, что снимает оверлей (SignatureWatcher.SearchArea). */
    static int[] Load(string file, out int w, out int h)
    {
        using var img = Image.Load<Rgb24>(file);
        int x0 = (int)(img.Width * 0.30), y0 = (int)(img.Height * 0.15), x1 = (int)(img.Width * 0.70), y1 = (int)(img.Height * 0.60);
        w = x1 - x0; h = y1 - y0;
        var px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) { var p = img[x + x0, y + y0]; px[y * w + x] = (p.R << 16) | (p.G << 8) | p.B; }
        return px;
    }

    static int Main(string[] args)
    {
        if (args.Length < 1) { Console.WriteLine("Использование: SignatureTrainer <папка со скриншотами> [--write]"); return 2; }
        bool write = args.Contains("--write");
        var files = Directory.GetFiles(args[0]).Where(f => new[] { ".jpg", ".jpeg", ".png" }.Contains(Path.GetExtension(f).ToLowerInvariant())).OrderBy(f => f).ToList();
        var samples = new List<(string file, SignatureReader.Hud hud, int digit, double aspect, float[] grid)>();

        foreach (var f in files)
        {
            var name = Path.GetFileNameWithoutExtension(f);
            var labels = Numbers(name);
            bool ship = name.Contains("корабль") || labels.Count >= 3;
            if (!ship) labels = labels.Take(1).ToList();
            var hud = HudOf(name);
            var words = SignatureReader.Scan(Load(f, out int w, out int h), w, h, hud);
            int taken = 0;
            if (Environment.GetEnvironmentVariable("SIGDEBUG") != null)
                foreach (var wd in words.Where(x => x.Glyphs.Count(g => !g.Comma) >= 2))
                    Console.WriteLine($"    {name} · [{wd.X},{wd.Y} h{wd.H}] '{wd.GuessText}' pin={wd.Pin} {wd.IconInfo} | " +
                        string.Join(" ", wd.Glyphs.Select(g => g.Comma ? "," : $"{g.W}x{g.H}")));
            foreach (var v in labels)
            {
                var text = v.ToString("#,0", Inv);
                string Pattern(string s) => string.Concat(s.Select(c => c == ',' ? ',' : 'd'));
                string WordPattern(SignatureReader.Word wd) => string.Concat(wd.Glyphs.Select(g => g.Comma ? ',' : 'd'));
                SignatureReader.Word word;
                if (ship)
                {
                    // три числа в одну строку: берём по порядку слева направо
                    var cands = words.Where(x => x.Glyphs.Count(g => g.Comma) == 1 && x.Glyphs.Count >= 5).ToList();
                    var row = cands.Select(c => cands.Where(x => Math.Abs(x.Y - c.Y) <= 0.8 * c.H && Math.Abs(x.H - c.H) <= 2).OrderBy(x => x.X).ToList())
                        .FirstOrDefault(r => r.Count == labels.Count);
                    word = row?[labels.IndexOf(v)];
                    if (word != null && WordPattern(word) != Pattern(text)) word = null;
                }
                else
                {
                    word = words.FirstOrDefault(x => x.Pin && WordPattern(x) == Pattern(text));
                    // выцветший HUD (яркий фон): булавка узнаётся только по форме, как в запасном проходе Find
                    word ??= SignatureReader.Scan(Load(f, out int lw, out int lh), lw, lh, hud, onlyPinned: true, loose: true)
                        .FirstOrDefault(x => WordPattern(x) == Pattern(text));
                }
                if (word == null) { Console.WriteLine($"  {name}: не нашёл {text}"); continue; }
                var digits = word.Glyphs.Where(g => !g.Comma).ToList();
                var ds = text.Where(char.IsDigit).ToList();
                for (int i = 0; i < digits.Count; i++) samples.Add((f, hud, ds[i] - '0', (double)digits[i].W / digits[i].H, digits[i].Grid));
                taken++;
            }
            Console.WriteLine($"{name}: образцов из чисел {taken}/{labels.Count}");
        }

        // Проверка «без своего скриншота»
        var full = SignatureTemplates.All;
        int ok = 0, wrong = 0, unread = 0;
        foreach (var f in files.Where(f => !Path.GetFileNameWithoutExtension(f).Contains("корабль") && Numbers(Path.GetFileNameWithoutExtension(f)).Count < 3))
        {
            SignatureTemplates.All = Build(samples.Where(s => s.file != f));
            int expected = Numbers(Path.GetFileNameWithoutExtension(f))[0];
            var found = SignatureReader.Find(Load(f, out int w, out int h), w, h);
            var got = found.Select(x => x.Value).Distinct().ToList();
            string verdict = got.Count == 0 ? "не прочитано" : got.SequenceEqual(new[] { expected }) ? "верно" : "ОШИБКА";
            if (verdict == "верно") ok++; else if (verdict == "ОШИБКА") wrong++; else unread++;
            Console.WriteLine($"  {Path.GetFileName(f),-28} ожидалось {expected,-6} прочитано {string.Join(",", got),-8} {verdict}" +
                (found.Count > 0 ? $"  запас {SignatureReader.Confidence(found[0]):0.00}" : ""));
        }
        // Опыт «цифры нет в образцах»: убираем все образцы цифры d своего HUD и смотрим, не узнаётся ли она как другая
        if (Environment.GetEnvironmentVariable("SIGMISSING") != null)
            foreach (var hud in samples.Select(x => x.hud).Distinct())
                foreach (var d in samples.Where(x => x.hud == hud).Select(x => x.digit).Distinct().OrderBy(x => x))
                {
                    SignatureTemplates.All = Build(samples.Where(x => !(x.hud == hud && x.digit == d)));
                    var res = samples.Where(x => x.hud == hud && x.digit == d)
                        .Select(x => SignatureReader.ClassifyGrid(x.grid, x.aspect)).ToList();
                    Console.WriteLine($"  без {d} ({hud}): " + string.Join(" ", res.Select(g => g.Digit >= 0 ? $"ПРИНЯТА КАК {g.Digit} ({g.Score:0.00}/{g.Margin:0.00})" : $"отказ→{g.Guess} ({g.Score:0.00}/{g.Margin:0.00})")));
                }

        // Проверка «со всеми образцами»: находит ли быстрый путь плашку и нет ли лишних чисел (у кадров сигнатур корабля — ни одного)
        // SIGCHECK — проверить готовые образцы из SignatureTemplates.g.cs (например, на уменьшенных копиях скриншотов)
        SignatureTemplates.All = Environment.GetEnvironmentVariable("SIGCHECK") != null ? full : Build(samples);
        int inOk = 0;
        foreach (var f in files)
        {
            var name = Path.GetFileNameWithoutExtension(f);
            var nums = Numbers(name);
            var expect = name.Contains("корабль") || nums.Count >= 3 ? new List<int>() : nums.Take(1).ToList();
            var px = Load(f, out int w, out int h);
            if (Environment.GetEnvironmentVariable("SIGDEBUG") != null) SignatureReader.Trace = t => Console.WriteLine($"    {name}: {t}");
            SignatureReader.Find(px, w, h);
            SignatureReader.Trace = null;
            for (int r = 0; r < 3; r++) SignatureReader.Find(px, w, h);
            var sw = System.Diagnostics.Stopwatch.StartNew();
            for (int r = 0; r < 9; r++) SignatureReader.Find(px, w, h);
            sw.Stop();
            var got = SignatureReader.Find(px, w, h).Select(x => x.Value).Distinct().ToList();
            bool good = got.SequenceEqual(expect);
            if (good) inOk++;
            Console.WriteLine($"  все образцы: {Path.GetFileName(f),-32} {string.Join(",", got),-10} {(good ? "ок" : "ОЖИДАЛОСЬ " + string.Join(",", expect))}  {sw.Elapsed.TotalMilliseconds / 10:0.0} мс");
        }
        Console.WriteLine($"Со всеми образцами: {inOk}/{files.Count}");
        SignatureTemplates.All = full;
        Console.WriteLine($"Итог: верно {ok}, не прочитано {unread}, ошибок {wrong}. Цифры в образцах: {string.Join("", samples.Select(s => s.digit).Distinct().OrderBy(d => d))}");

        if (write)
        {
            var path = Path.Combine(AppContext.BaseDirectory, "../../../../SCMinersOverlay/SignatureTemplates.g.cs");
            File.WriteAllText(Path.GetFullPath(path), Render(samples));
            Console.WriteLine("Записано: " + Path.GetFullPath(path));
        }
        return wrong == 0 ? 0 : 1;
    }

    static List<int> Numbers(string name) =>
        name.Split(' ', '_').Where(t => t.Length > 0 && t.All(char.IsDigit)).Select(t => int.Parse(t, Inv)).ToList();

    /** Чей HUD — по имени корабля в начале имени файла. */
    static SignatureReader.Hud HudOf(string name)
    {
        var n = name.ToLowerInvariant();
        if (n.StartsWith("hyun")) return SignatureReader.Hud.Purple;
        if (n.StartsWith("golem") || n.StartsWith("mole")) return SignatureReader.Hud.Orange;
        return SignatureReader.Hud.Yellow;
    }

    /** Все образцы как есть (сравнение с ближайшим). */
    static SignatureTemplates.T[] Build(IEnumerable<(string file, SignatureReader.Hud hud, int digit, double aspect, float[] grid)> samples) =>
        samples.Select(s => new SignatureTemplates.T(s.hud, s.digit, s.aspect, s.grid)).ToArray();

    static string Render(List<(string file, SignatureReader.Hud hud, int digit, double aspect, float[] grid)> samples)
    {
        string Arr(float[] g) => string.Join(", ", g.Select(x => x.ToString("0.00", Inv) + "f"));
        var sb = new StringBuilder();
        sb.AppendLine("// Образцы цифр HUD для SignatureReader. Сгенерировано windows-overlay/SignatureTrainer по скриншотам игры.");
        sb.AppendLine("namespace SCMinersOverlay");
        sb.AppendLine("{");
        sb.AppendLine("    static class SignatureTemplates");
        sb.AppendLine("    {");
        sb.AppendLine("        public sealed class T");
        sb.AppendLine("        {");
        sb.AppendLine("            public readonly SignatureReader.Hud Hud; public readonly int Digit; public readonly double Aspect; public readonly float[] Grid;");
        sb.AppendLine("            public T(SignatureReader.Hud hud, int digit, double aspect, float[] grid) { Hud = hud; Digit = digit; Aspect = aspect; Grid = grid; }");
        sb.AppendLine("        }");
        sb.AppendLine();
        sb.AppendLine("        public static T[] All =");
        sb.AppendLine("        {");
        foreach (var s in samples.OrderBy(s => s.hud).ThenBy(s => s.digit).ThenBy(s => s.file, StringComparer.Ordinal))
            sb.AppendLine($"            new T(SignatureReader.Hud.{s.hud}, {s.digit}, {s.aspect.ToString("0.000", Inv)}, new float[] {{ {Arr(s.grid)} }}), // {Path.GetFileNameWithoutExtension(s.file)}");
        sb.AppendLine("        };");
        sb.AppendLine("    }");
        sb.AppendLine("}");
        return sb.ToString();
    }
}
