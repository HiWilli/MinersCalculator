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
 * Имя файла — число на плашке: «8000.jpg», «17200 v2.png». Скриншот сигнатур корабля (ИК, ЭМ, сечение)
 * помечается словом «корабль»: «7999 41023 20750 корабль.jpg» — числа слева направо.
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
        var samples = new List<(string file, int digit, double aspect, float[] grid)>();

        foreach (var f in files)
        {
            var name = Path.GetFileNameWithoutExtension(f);
            bool ship = name.Contains("корабль");
            var labels = name.Split(' ', '_').Where(t => t.Length > 0 && t.All(char.IsDigit)).Select(int.Parse).ToList();
            if (!ship) labels = labels.Take(1).ToList();
            var words = SignatureReader.Scan(Load(f, out int w, out int h), w, h);
            int taken = 0;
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
                    var row = cands.Select(c => cands.Where(x => Math.Abs(x.Y - c.Y) <= 2 && Math.Abs(x.H - c.H) <= 1).OrderBy(x => x.X).ToList())
                        .FirstOrDefault(r => r.Count == labels.Count);
                    word = row?[labels.IndexOf(v)];
                    if (word != null && WordPattern(word) != Pattern(text)) word = null;
                }
                else
                {
                    word = words.FirstOrDefault(x => x.Pin && WordPattern(x) == Pattern(text));
                    // выцветший HUD (яркий фон): булавка узнаётся только по форме, как в запасном проходе Find
                    word ??= SignatureReader.Scan(Load(f, out int lw, out int lh), lw, lh, onlyPinned: true, loose: true)
                        .FirstOrDefault(x => WordPattern(x) == Pattern(text));
                }
                if (word == null) { Console.WriteLine($"  {name}: не нашёл {text}"); continue; }
                var digits = word.Glyphs.Where(g => !g.Comma).ToList();
                var ds = text.Where(char.IsDigit).ToList();
                for (int i = 0; i < digits.Count; i++) samples.Add((f, ds[i] - '0', (double)digits[i].W / digits[i].H, digits[i].Grid));
                taken++;
            }
            Console.WriteLine($"{name}: образцов из чисел {taken}/{labels.Count}");
        }

        // Проверка «без своего скриншота»
        var full = SignatureTemplates.All;
        int ok = 0, wrong = 0, unread = 0;
        foreach (var f in files.Where(f => !Path.GetFileNameWithoutExtension(f).Contains("корабль")))
        {
            SignatureTemplates.All = Build(samples.Where(s => s.file != f));
            int expected = int.Parse(Path.GetFileNameWithoutExtension(f).Split(' ', '_')[0], Inv);
            var found = SignatureReader.Find(Load(f, out int w, out int h), w, h);
            var got = found.Select(x => x.Value).Distinct().ToList();
            string verdict = got.Count == 0 ? "не прочитано" : got.SequenceEqual(new[] { expected }) ? "верно" : "ОШИБКА";
            if (verdict == "верно") ok++; else if (verdict == "ОШИБКА") wrong++; else unread++;
            Console.WriteLine($"  {Path.GetFileName(f),-28} ожидалось {expected,-6} прочитано {string.Join(",", got),-8} {verdict}" +
                (found.Count > 0 ? $"  запас {SignatureReader.Confidence(found[0]):0.00}" : ""));
        }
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

    /** Все образцы как есть (сравнение с ближайшим). Шестёрки пока нет на скриншотах — берём перевёрнутую девятку. */
    static SignatureTemplates.T[] Build(IEnumerable<(string file, int digit, double aspect, float[] grid)> samples)
    {
        var list = samples.Select(s => new SignatureTemplates.T(s.digit, s.aspect, s.grid)).ToList();
        if (!list.Any(t => t.Digit == 6))
            list.AddRange(list.Where(t => t.Digit == 9).ToList().Select(t => new SignatureTemplates.T(6, t.Aspect, t.Grid.Reverse().ToArray())));
        return list.ToArray();
    }

    static string Render(List<(string file, int digit, double aspect, float[] grid)> samples)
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
        sb.AppendLine("            public readonly int Digit; public readonly double Aspect; public readonly float[] Grid;");
        sb.AppendLine("            public T(int digit, double aspect, float[] grid) { Digit = digit; Aspect = aspect; Grid = grid; }");
        sb.AppendLine("        }");
        sb.AppendLine();
        sb.AppendLine("        public static T[] All =");
        sb.AppendLine("        {");
        foreach (var s in samples.OrderBy(s => s.digit).ThenBy(s => s.file, StringComparer.Ordinal))
            sb.AppendLine($"            new T({s.digit}, {s.aspect.ToString("0.000", Inv)}, new float[] {{ {Arr(s.grid)} }}), // {Path.GetFileNameWithoutExtension(s.file)}");
        if (!samples.Any(s => s.digit == 6))
            foreach (var s in samples.Where(s => s.digit == 9).OrderBy(s => s.file, StringComparer.Ordinal))
                sb.AppendLine($"            new T(6, {s.aspect.ToString("0.000", Inv)}, new float[] {{ {Arr(s.grid.Reverse().ToArray())} }}), // перевёрнутая 9 ({Path.GetFileNameWithoutExtension(s.file)}): скриншота с шестёркой пока нет");
        sb.AppendLine("        };");
        sb.AppendLine("    }");
        sb.AppendLine("}");
        return sb.ToString();
    }
}
