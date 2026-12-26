using System;
using System.Collections.Generic;
using System.Linq;

namespace SCMinersOverlay
{
    /**
     * Распознавание сигнатуры, которую HUD показывает после импульса сканирования (Tab):
     * плашка «значок-булавка + число вида 17,200». Только по пикселям снимка экрана: память игры не читается.
     *
     * Цифры светлые, почти белые; значок цветной, и цвет зависит от корабля (у каждого свой HUD):
     * жёлто-зелёный у Prospector, сиреневый у Hyūn, оранжевый у Golem и MOLE. По цвету значок и цифры
     * отличаются друг от друга и от фона. Число — ряд светлых пятен одной высоты, справа от значка.
     * Цифра определяется сравнением с образцами (SignatureTemplates.g.cs), снятыми со скриншотов игры.
     * Шрифт у кораблей тоже разный, но сравниваем со всеми образцами сразу: цифру, которой ещё нет
     * на скриншотах одного корабля, часто узнаём по похожему шрифту другого (проверено SignatureTrainer:
     * так ошибок заметно меньше, чем при сравнении только со «своими» образцами).
     * Значки сигнатур корабля (ИК, ЭМ, сечение) другой формы: такие числа отбрасываются.
     *
     * Пиксели — 0xRRGGBB, построчно. Класс не зависит от System.Drawing, поэтому проверяется и на Linux.
     */
    static class SignatureReader
    {
        public const int GW = 6, GH = 9;

        /** Цвет значка-булавки — по нему понятно, чей это HUD и с какими образцами цифр сравнивать. */
        public enum Hud { Yellow, Purple, Orange }
        public static readonly Hud[] Huds = { Hud.Yellow, Hud.Purple, Hud.Orange };

        public sealed class Glyph
        {
            public int X, Y, W, H;
            public bool Comma;
            public float[] Grid;
            public int Digit = -1, Guess = -1;
            public double Score, Margin;
        }

        public sealed class Word
        {
            public int X, Y, W, H;
            public readonly List<Glyph> Glyphs = new List<Glyph>();
            public bool Pin;
            public Hud Hud;
            public string IconInfo = "";
            public int Value = -1;
            public string Text => string.Concat(Glyphs.Select(g => g.Comma ? "," : g.Digit >= 0 ? g.Digit.ToString() : "?"));
            public string GuessText => string.Concat(Glyphs.Select(g => g.Comma ? "," : g.Guess.ToString()));
        }

        /** Светлый бело-голубой: цифры. */
        static bool IsText(int p)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            return g >= 185 && b >= 170 && r >= 130 && Math.Abs(g - b) < 40;
        }

        /** Цифры на выцветшем HUD: фон сам светлый (~185), поэтому порог выше. */
        static bool IsTextHi(int p)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            return g >= 215 && b >= 200 && r >= 150 && Math.Abs(g - b) < 40;
        }

        /** Цифры у сиреневой булавки (Hyūn): белые с голубым или зелёным отливом. */
        static bool IsTextPurple(int p)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            return g >= 180 && b >= 170 && r >= 140;
        }

        /** Цифры у оранжевой булавки (Golem, MOLE): бежевые или бледно-зелёные; сама булавка (R заметно больше G) не подходит. */
        static bool IsTextOrange(int p)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            return g >= 170 && b >= 120 && r >= 150 && r <= g + 15 && g >= b - 25;
        }

        static Func<int, bool> TextOf(Hud hud, bool loose) =>
            hud == Hud.Purple ? IsTextPurple : hud == Hud.Orange ? IsTextOrange : loose ? (Func<int, bool>)IsTextHi : IsText;

        /**
         * Значок у числа. Жёлто-зелёный (Prospector): оранжевые надписи HUD (R > G) не подходят.
         * Сиреневый (Hyūn): синий канал заметно сильнее зелёного. Оранжевый (Golem, MOLE): R > G > B; у Golem на светлом
         * фоне булавка желтеет (R − G ≈ 10–30), у Prospector R − G не больше ~5.
         */
        static bool IsIcon(int p, Hud hud)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            switch (hud)
            {
                case Hud.Purple: return b >= 200 && b - g >= 50 && r >= 90 && r <= b - 30;
                case Hud.Orange: return r >= 200 && r - g >= 8 && g - b >= 40;
                default: return g >= 170 && r >= 140 && g - b >= 35 && r <= g + 10;
            }
        }

        /**
         * Запасной вариант для значка: на ярком фоне (солнце за кабиной) HUD выцветает, и жёлто-зелёная
         * булавка становится почти белой. Тогда значок узнаём только по форме среди светлых точек.
         */
        static bool IsBright(int p)
        {
            int r = (p >> 16) & 255, g = (p >> 8) & 255;
            return g >= 185 && r >= 150 && r <= g + 10;
        }

        struct Comp { public int X0, Y0, X1, Y1, N; public int W => X1 - X0 + 1; public int H => Y1 - Y0 + 1; }

        static List<Comp> Components(int[] px, int w, int h, Func<int, bool> on)
        {
            var mark = new bool[w * h];
            for (int i = 0; i < mark.Length; i++) mark[i] = on(px[i]);
            return Components(mark, w, h);
        }

        /** Связные пятна (8-связность). Маска портится: посещённые точки гасятся. */
        static List<Comp> Components(bool[] mark, int w, int h)
        {
            var res = new List<Comp>();
            var stack = new Stack<int>();
            for (int i = 0; i < mark.Length; i++)
            {
                if (!mark[i]) continue;
                var c = new Comp { X0 = i % w, X1 = i % w, Y0 = i / w, Y1 = i / w };
                mark[i] = false; stack.Push(i);
                while (stack.Count > 0)
                {
                    int k = stack.Pop(), x = k % w, y = k / w;
                    c.N++;
                    if (x < c.X0) c.X0 = x; if (x > c.X1) c.X1 = x; if (y < c.Y0) c.Y0 = y; if (y > c.Y1) c.Y1 = y;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++)
                        {
                            int nx = x + dx, ny = y + dy;
                            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                            int j = ny * w + nx;
                            if (mark[j]) { mark[j] = false; stack.Push(j); }
                        }
                }
                res.Add(c);
            }
            return res;
        }

        [ThreadStatic] static bool[][] iconMasks;

        /** Все числа на снимке; Value ≥ 0 — у тех, что надёжно прочитаны и стоят у значка-булавки. */
        public static List<Word> Scan(int[] px, int w, int h, Hud hud = Hud.Yellow, bool onlyPinned = false, bool loose = false)
        {
            Func<int, bool> isText = TextOf(hud, loose);
            var comps = Components(px, w, h, isText).Where(c => c.N >= 2 && c.H <= 60 && c.W <= 90).OrderBy(c => c.X0).ToList();
            var used = new bool[comps.Count];
            var words = new List<Word>();
            for (int s = 0; s < comps.Count; s++)
            {
                var seed = comps[s];
                if (used[s] || seed.H < 5 || seed.W > 1.6 * seed.H || seed.N < seed.H) continue;
                int H = seed.H, top = seed.Y0, bottom = seed.Y1, right = seed.X1;
                var parts = new List<(Comp c, bool comma)> { (seed, false) };
                used[s] = true;
                while (true)
                {
                    int best = -1; bool bestComma = false;
                    for (int k = s + 1; k < comps.Count; k++)
                    {
                        if (used[k]) continue;
                        var c = comps[k];
                        if (c.X0 <= right) continue;
                        if (c.X0 - right - 1 > 0.9 * H) break; // дальше только правее
                        bool digit = Math.Abs(c.Y0 - top) <= 0.25 * H + 1 && Math.Abs(c.H - H) <= 0.25 * H + 1;
                        bool comma = c.H <= 0.65 * H && c.W <= 0.5 * H + 1 && c.Y0 >= top + 0.45 * H && c.Y1 <= bottom + 0.5 * H + 1;
                        if (!digit && !comma) continue;
                        if (best < 0 || c.X0 < comps[best].X0) { best = k; bestComma = !digit; }
                    }
                    if (best < 0) break;
                    used[best] = true;
                    parts.Add((comps[best], bestComma));
                    right = comps[best].X1;
                }
                // хвостовая запятая — не часть числа
                while (parts.Count > 1 && parts[parts.Count - 1].comma) parts.RemoveAt(parts.Count - 1);

                var word = new Word { X = seed.X0, Y = top, W = right - seed.X0 + 1, H = H, Hud = hud };
                double digitW = parts.Where(p => !p.comma && p.c.W >= 0.45 * H).Select(p => (double)p.c.W).DefaultIfEmpty(0.65 * H).Min();
                foreach (var (c, comma) in parts)
                {
                    if (comma) { word.Glyphs.Add(new Glyph { X = c.X0, Y = c.Y0, W = c.W, H = c.H, Comma = true }); continue; }
                    // слипшиеся цифры делим поровну
                    int n = c.W > 1.35 * digitW ? Math.Max(1, (int)Math.Round((c.W + 1) / (digitW + 1))) : 1;
                    for (int i = 0; i < n; i++)
                    {
                        int x0 = c.X0 + c.W * i / n, x1 = c.X0 + c.W * (i + 1) / n - 1;
                        word.Glyphs.Add(new Glyph { X = x0, Y = c.Y0, W = x1 - x0 + 1, H = c.H });
                    }
                }
                // общая строка для всех цифр: рамки отдельных пятен «гуляют» на пиксель, а образцы должны совпасть
                var digits = word.Glyphs.Where(g => !g.Comma).ToList();
                int lineTop = digits.Min(g => g.Y), lineBottom = digits.Max(g => g.Y + g.H - 1);
                word.Y = lineTop; word.H = lineBottom - lineTop + 1;
                CheckIcon(px, w, h, word, loose);
                if (onlyPinned && !word.Pin) continue;
                foreach (var g in digits)
                {
                    g.Y = lineTop; g.H = word.H;
                    TightenX(px, w, g, isText);
                    // окно постоянной ширины по центру тяжести цифры: так рамка не зависит от того,
                    // попал ли бледный крайний столбец в порог (узкая «1» просто стоит посередине окна)
                    double cx = Centroid(px, w, g, loose ? 200 : 120), boxW = 0.72 * g.H;
                    g.Grid = Sample(px, w, h, cx - boxW / 2, g.Y, boxW, g.H, loose);
                    Classify(g);
                }
                word.Value = Parse(word);
                words.Add(word);
            }
            return words;
        }

        /** Подрезка пустых краёв после деления слипшихся цифр. */
        static void TightenX(int[] px, int w, Glyph g, Func<int, bool> isText)
        {
            bool Col(int x) { for (int y = g.Y; y < g.Y + g.H; y++) if (isText(px[y * w + x])) return true; return false; }
            while (g.W > 1 && !Col(g.X)) { g.X++; g.W--; }
            while (g.W > 1 && !Col(g.X + g.W - 1)) g.W--;
        }

        static double Centroid(int[] px, int w, Glyph g, int floor)
        {
            double sum = 0, sx = 0;
            for (int y = g.Y; y < g.Y + g.H; y++)
                for (int x = g.X; x < g.X + g.W; x++)
                {
                    int p = px[y * w + x];
                    double v = Math.Max(0, Math.Min((p >> 8) & 255, p & 255) - floor);
                    sum += v; sx += v * (x + 0.5);
                }
            return sum > 0 ? sx / sum : g.X + g.W / 2.0;
        }

        /** Яркость цифры (по меньшему из G и B, чтобы фон-небо не сливался) в сетке GW×GH, 0…1. */
        static float[] Sample(int[] px, int w, int h, double X, int Y, double W, int H, bool loose = false)
        {
            float V(int x, int y)
            {
                if (x < 0 || y < 0 || x >= w || y >= h) return 0;
                int p = px[y * w + x];
                return Math.Min((p >> 8) & 255, p & 255);
            }
            float lo = float.MaxValue, hi = 0;
            var all = new List<float>();
            for (int y = Y - 1; y <= Y + H; y++)
                for (int x = (int)Math.Floor(X) - 1; x <= (int)Math.Ceiling(X + W); x++) { float v = V(x, y); all.Add(v); if (v < lo) lo = v; if (v > hi) hi = v; }
            // выцветший HUD: фон светлый и неровный (тёмная подложка плашки местами) — за ноль берём медиану окна,
            // цифры занимают меньше половины его площади
            if (loose) { all.Sort(); lo = Math.Max(lo, all[all.Count / 2]); }
            var grid = new float[GW * GH];
            for (int gy = 0; gy < GH; gy++)
                for (int gx = 0; gx < GW; gx++)
                {
                    // среднее по клетке с билинейной выборкой 3×3 — работает и когда клетка меньше пикселя
                    double sum = 0;
                    for (int sy = 0; sy < 3; sy++)
                        for (int sx = 0; sx < 3; sx++)
                        {
                            double fx = X + (gx + (sx + 0.5) / 3.0) * W / GW, fy = Y - 0.5 + (gy + (sy + 0.5) / 3.0) * H / GH;
                            int ix = (int)Math.Floor(fx), iy = (int)Math.Floor(fy);
                            double ax = fx - ix, ay = fy - iy;
                            sum += V(ix, iy) * (1 - ax) * (1 - ay) + V(ix + 1, iy) * ax * (1 - ay) + V(ix, iy + 1) * (1 - ax) * ay + V(ix + 1, iy + 1) * ax * ay;
                        }
                    grid[gy * GW + gx] = (float)Math.Max(0, Math.Min(1, (sum / 9 - lo) / Math.Max(1, hi - lo)));
                }
            return grid;
        }

        static double Correlation(float[] a, float[] b)
        {
            int n = a.Length;
            double ma = 0, mb = 0;
            for (int i = 0; i < n; i++) { ma += a[i]; mb += b[i]; }
            ma /= n; mb /= n;
            double sab = 0, saa = 0, sbb = 0;
            for (int i = 0; i < n; i++) { double x = a[i] - ma, y = b[i] - mb; sab += x * y; saa += x * x; sbb += y * y; }
            return saa <= 0 || sbb <= 0 ? 0 : sab / Math.Sqrt(saa * sbb);
        }

        /** Отладка (SignatureTrainer): что нашлось похожего на значок. */
        public static Action<string> Trace { get; set; }

        public const double MinScore = 0.60, MinMargin = 0.08;

        /** Ближайший образец; запас (Margin) — до лучшего образца другой цифры. */
        static void Classify(Glyph g)
        {
            double aspect = (double)g.W / g.H;
            var best = new double[10];
            for (int d = 0; d < 10; d++) best[d] = -9;
            foreach (var t in SignatureTemplates.All)
            {
                // «1» узкая: растянутая в сетку она похожа на сплошной брусок, поэтому учитываем и пропорции
                double s = Correlation(g.Grid, t.Grid) - 1.5 * Math.Abs(aspect - t.Aspect);
                if (s > best[t.Digit]) best[t.Digit] = s;
            }
            int top = Array.IndexOf(best, best.Max());
            double second = best.Where((v, d) => d != top).Max();
            g.Guess = top; g.Score = best[top]; g.Margin = best[top] - second;
            g.Digit = g.Score >= MinScore && g.Margin >= MinMargin ? top : -1;
        }

        /** Для проверки образцов (SignatureTrainer): как была бы узнана цифра с такой сеткой и пропорциями. */
        public static Glyph ClassifyGrid(float[] grid, double aspect)
        {
            var g = new Glyph { W = (int)Math.Round(aspect * 1000), H = 1000, Grid = grid };
            Classify(g);
            return g;
        }

        /** Число в формате «1,234» или «1,234,567»: первая группа 1–3 цифры, остальные ровно по 3. */
        static int Parse(Word word)
        {
            if (!word.Pin || word.Glyphs.Count == 0 || word.Glyphs.Any(g => !g.Comma && g.Digit < 0)) return -1;
            var groups = word.Text.Split(',');
            // все сигнатуры в игре не меньше 2 000: число без запятой — это обрывок плашки (мелкий шрифт развалился)
            if (groups.Length < 2 || groups[0].Length < 1 || groups[0].Length > 3 || groups.Skip(1).Any(gr => gr.Length != 3) || groups.Length > 3) return -1;
            return int.TryParse(string.Concat(groups), out int v) ? v : -1;
        }

        /**
         * Значок слева от числа. Булавка ростом около двух цифр (кольцо и под ним подставка),
         * почти квадратная; значки ИК/ЭМ/сечения у сигнатур корабля ниже — около высоты цифры.
         */
        static void CheckIcon(int[] px, int w, int h, Word word, bool loose = false)
        {
            int H = word.H;
            // край цифры сглажен и на цветной подложке бывает того же оттенка, что значок, — столбец у цифры не берём
            int x0 = Math.Max(0, word.X - 4 * H), x1 = word.X - 2;
            int y0 = Math.Max(0, word.Y - 2 * H), y1 = Math.Min(h - 1, word.Y + 3 * H);
            if (x1 <= x0) return;
            int n = 0, bx0 = int.MaxValue, by0 = int.MaxValue, bx1 = -1, by1 = -1;
            for (int y = y0; y <= y1; y++)
                for (int x = x0; x <= x1; x++)
                    if (loose ? IsBright(px[y * w + x]) : IsIcon(px[y * w + x], word.Hud))
                    {
                        n++;
                        if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y;
                    }
            if (n == 0) { word.IconInfo = "нет значка"; return; }
            double ih = (by1 - by0 + 1.0) / H, iw = (bx1 - bx0 + 1.0) / H, gap = (word.X - bx1 - 1.0) / H;
            double cy = ((by0 + by1) / 2.0 - (word.Y + (H - 1) / 2.0)) / H;
            double fill = n / ((by1 - by0 + 1.0) * (bx1 - bx0 + 1.0));
            word.IconInfo = $"значок h={ih:0.00} w={iw:0.00} зазор={gap:0.00} cy={cy:0.00} заполн={fill:0.00} n={n}";
            double dens = n / (double)(H * H);
            // при крупном интерфейсе (3440×1440) цифры относительно булавки выше: булавка ≈ 1,6–1,9 цифры, а не 2+
            word.Pin = ih >= 1.5 && ih <= 2.7 && iw >= 1.2 && iw <= 2.5 && gap >= 0.3 && gap <= 1.6 && Math.Abs(cy) <= 0.6
                && fill >= 0.2 && fill <= 0.5 && dens >= 0.6 && dens <= 2.0;
        }

        /** Самый неуверенный разряд числа: чем больше, тем надёжнее прочтение. */
        public static double Confidence(Word word) =>
            word.Glyphs.Where(g => !g.Comma).Select(g => g.Margin).DefaultIfEmpty(0).Min();

        /**
         * Быстрый путь для живого снимка: сначала бледно-жёлто-зелёные значки (их на экране мало),
         * и только справа от похожих на булавку — разбор числа. Возвращает прочитанные числа у булавки.
         */
        public static List<Word> Find(int[] px, int w, int h) => Find(px, w, h, out _);

        /** sawPin — на снимке была плашка с булавкой, даже если число прочитать не удалось. */
        public static List<Word> Find(int[] px, int w, int h, out bool sawPin)
        {
            // маски значков всех цветов за один проход, без делегата на каждый пиксель: это самая частая работа
            if (iconMasks == null || iconMasks[0].Length != w * h) iconMasks = new[] { new bool[w * h], new bool[w * h], new bool[w * h] };
            bool[] yellow = iconMasks[0], purple = iconMasks[1], orange = iconMasks[2];
            for (int i = 0; i < w * h; i++)
            {
                int p = px[i], r = (p >> 16) & 255, g = (p >> 8) & 255, bl = p & 255;
                yellow[i] = g >= 170 && r >= 140 && g - bl >= 35 && r <= g + 10;
                purple[i] = bl >= 200 && bl - g >= 50 && r >= 90 && r <= bl - 30;
                orange[i] = r >= 200 && r - g >= 8 && g - bl >= 40;
            }
            sawPin = false;
            var found = new List<Word>();
            foreach (var hud in Huds)
            {
                found.AddRange(Find(px, w, h, iconMasks[(int)hud], hud, false, out bool saw));
                sawPin |= saw;
            }
            // жёлто-оранжевая булавка Golem может попасть и в жёлтую маску: одна плашка — одно число, самое уверенное
            found = found.OrderByDescending(Confidence)
                .Aggregate(new List<Word>(), (acc, x) => { if (!acc.Any(a => Math.Abs(a.X - x.X) < 2 * x.H && Math.Abs(a.Y - x.Y) < x.H)) acc.Add(x); return acc; });
            if (found.Count > 0) return found;
            // ничего не прочитали — возможно, HUD Prospector выцвел на ярком фоне: ищем булавку по форме среди светлых точек
            var mask = iconMasks[0];
            for (int i = 0; i < w * h; i++)
            {
                int p = px[i], r = (p >> 16) & 255, g = (p >> 8) & 255;
                mask[i] = g >= 185 && r >= 150 && r <= g + 10;
            }
            found = Find(px, w, h, mask, Hud.Yellow, true, out bool sawLoose);
            sawPin |= sawLoose;
            return found;
        }

        /** Маска портится (см. Components). */
        static List<Word> Find(int[] px, int w, int h, bool[] mask, Hud hud, bool loose, out bool sawPin)
        {
            sawPin = false;
            var icons = Components(mask, w, h).Where(c => c.N >= 3).ToList();
            // кольцо булавки и подставка под ним — отдельные пятна: объединяем близкие
            var boxes = new List<Comp>();
            foreach (var c in icons.OrderBy(c => c.Y0))
            {
                int k = boxes.FindIndex(b => c.X0 <= b.X1 + 2 && c.X1 >= b.X0 - 2 && c.Y0 <= b.Y1 + 3 && c.Y1 >= b.Y0 - 3);
                if (k < 0) { boxes.Add(c); continue; }
                var b0 = boxes[k];
                boxes[k] = new Comp { X0 = Math.Min(b0.X0, c.X0), Y0 = Math.Min(b0.Y0, c.Y0), X1 = Math.Max(b0.X1, c.X1), Y1 = Math.Max(b0.Y1, c.Y1), N = b0.N + c.N };
            }
            var found = new List<Word>();
            foreach (var b in boxes)
            {
                // булавка: почти квадратная рамка, заполнена примерно на треть (кольцо + подставка)
                double fill = b.N / (double)(b.W * b.H);
                if (Trace != null && b.H >= 8) Trace($"{hud} box [{b.X0},{b.Y0} {b.W}x{b.H}] fill={fill:0.00} n={b.N}");
                if (b.H < 8 || b.H > 90 || b.W < 0.6 * b.H || b.W > 1.25 * b.H || fill < 0.18 || fill > 0.5) continue;
                double dh = b.H / 2.1; // примерная высота цифр
                int x0 = Math.Max(0, b.X0 - 2), x1 = Math.Min(w - 1, (int)(b.X1 + 10 * dh));
                int y0 = Math.Max(0, (int)(b.Y0 - 0.5 * dh)), y1 = Math.Min(h - 1, (int)(b.Y1 + 0.5 * dh));
                int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
                var sub = new int[cw * ch];
                for (int y = 0; y < ch; y++) Array.Copy(px, (y0 + y) * w + x0, sub, y * cw, cw);
                var pinned = Scan(sub, cw, ch, hud, true, loose);
                if (pinned.Count > 0) sawPin = true;
                foreach (var word in pinned.Where(x => x.Value >= 0))
                {
                    word.X += x0; word.Y += y0;
                    foreach (var g in word.Glyphs) { g.X += x0; g.Y += y0; }
                    found.Add(word);
                }
            }
            // кольцо и подставка иногда дают две рамки над одной плашкой
            return found.GroupBy(x => (x.X, x.Y)).Select(g => g.First()).ToList();
        }

        /** Значения сигнатур с плашкой-булавкой, прочитанные на снимке. */
        public static List<int> Read(int[] px, int w, int h) =>
            Find(px, w, h).Select(x => x.Value).Distinct().ToList();
    }
}
