using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Text;

namespace SCMinersOverlay
{
    sealed class Ore
    {
        public readonly string Id, Name, Rarity, Note;
        public readonly int Signature;
        public readonly string[] Aliases;
        public Ore(string id, string name, int signature, string rarity, string note, string[] aliases)
        { Id = id; Name = name; Signature = signature; Rarity = rarity; Note = note; Aliases = aliases; }
        public string RuName => Aliases.Length > 0 ? Aliases[0] : "";
        public Color Color => OreData.RarityColor(Rarity);
    }

    sealed class Salvage
    {
        public readonly string Name; public readonly int Base;
        public Salvage(string name, int b) { Name = name; Base = b; }
    }

    /** Строка табло: одна сигнатура-база (руды с одинаковой базой — одной строкой). */
    sealed class BoardRow
    {
        public string Name; public int Base; public Color Color;
        public int MaxRocks = 99;   // больше камней в скоплении не бывает (см. OreData.MaxRocks)
    }

    static partial class OreData
    {
        public static Ore ById(string id) => Ores.FirstOrDefault(o => o.Id == id);

        public static Color RarityColor(string r)
        {
            switch (r)
            {
                case "COMMON": return Color.FromArgb(0xB7, 0xC3, 0xD4);
                case "UNCOMMON": return Color.FromArgb(0x7F, 0xD9, 0xA8);
                case "RARE": return Color.FromArgb(0x6F, 0xB6, 0xFF);
                case "EPIC": return Color.FromArgb(0xAF, 0xA3, 0xD6);
                case "LEGENDARY": return Color.FromArgb(0xF5, 0xC2, 0x7A);
                default: return Color.FromArgb(0x7F, 0xE3, 0xE8); // самоцветы
            }
        }

        public static readonly Color SalvageColor = Color.FromArgb(0xF2, 0xB8, 0x8C);

        /** Строки табло для выбранных руд, по возрастанию сигнатуры. */
        public static List<BoardRow> Rows(IEnumerable<string> ids, bool salvage, bool russian, bool clusterLimit = false)
        {
            var set = new HashSet<string>(ids);
            var rows = Ores.Where(o => set.Contains(o.Id) && o.Signature > 0)
                .GroupBy(o => o.Signature)
                .Select(g => new BoardRow
                {
                    Base = g.Key, Color = g.First().Color,
                    Name = string.Join("/", g.Select(o => russian && o.RuName != "" ? o.RuName : o.Name)),
                    MaxRocks = clusterLimit ? g.Max(o => MaxRocksOf(o.Id)) : 99,
                }).ToList();
            if (salvage) rows.AddRange(Other.Select(s => new BoardRow { Base = s.Base, Name = s.Name.Replace("Обломки кораблей (сальваж)", "Сальваж").Replace("Обломки ", "Сальваж "), Color = SalvageColor }));
            return rows.OrderBy(r => r.Base).ToList();
        }

        // ---------- Сколько камней бывает в скоплении (cryon.rocks, игра 5.0.0) ----------

        /**
         * Наибольшее число камней в скоплении по типу камня. Меньше бывает (часть камней уже выкопана
         * или далеко от точки скана — у нас есть снимки Torite ×1), больше — нет.
         * Tungsten своего камня не имеет (встречается в Laranite/Lindinium) — взят как у соседей по уровню.
         * Самоцветы без данных (Carinite, Sadaryx, Jaclium, Saldynium) — по наибольшему у самоцветов.
         */
        static readonly Dictionary<string, int> MaxRocks = new Dictionary<string, int>
        {
            ["quantainium"] = 2, ["stileron"] = 2, ["savrilium"] = 2,
            ["riccite"] = 3, ["lindinium"] = 3, ["ouratite"] = 3,
            ["gold"] = 4, ["bexalite"] = 4, ["taranite"] = 4, ["borase"] = 4, ["beryl"] = 4,
            ["agricium"] = 5, ["tungsten"] = 5, ["laranite"] = 5, ["titanium"] = 5, ["torite"] = 5, ["aslarite"] = 5,
            ["ice"] = 6, ["hephaestanite"] = 6, ["quartz"] = 6, ["tin"] = 6, ["copper"] = 6,
            ["aluminum"] = 6, ["corundum"] = 6, ["iron"] = 6, ["silicon"] = 6,
            ["glacosite"] = 21, ["aphorite"] = 21, ["dolivine"] = 21, ["beradom"] = 21,
            ["feynmaline"] = 25, ["hadanite"] = 25, ["janalite"] = 25,
        };
        const int GemMaxRocks = 25, SalvageMaxCount = 20;

        public static int MaxRocksOf(string id) => MaxRocks.TryGetValue(id, out var n) ? n : GemMaxRocks;

        // ---------- Что за руда по сигнатуре (как в Android: Mining.matchSignature) ----------

        public sealed class SigMatch
        {
            public string Names; public int Base, Count; public Color Color;
        }

        /**
         * Сигнатура = база × число камней; допуск — 0,25 %, но не меньше 10. Сначала меньшее число камней.
         * clusterLimit — не предлагать руду, если столько камней в её скоплении не бывает.
         */
        public static List<SigMatch> MatchSignature(int value, bool russian, bool clusterLimit = false)
        {
            var res = new List<SigMatch>();
            if (value <= 0) return res;
            double tol = Math.Max(10, value * 0.0025);
            int Max(Ore o) => clusterLimit ? MaxRocksOf(o.Id) : SalvageMaxCount;
            string Name(Ore o) => russian && o.RuName != "" ? o.RuName : o.Name;
            foreach (var g in Ores.Where(o => o.Signature > 0).GroupBy(o => o.Signature))
                for (int n = 1, top = g.Max(Max); n <= top; n++)
                    if (Math.Abs(value - g.Key * n) <= tol)
                        res.Add(new SigMatch { Names = string.Join("/", g.Where(o => Max(o) >= n).Select(Name)), Base = g.Key, Count = n, Color = g.First().Color });
            foreach (var o in Other)
                for (int n = 1; n <= SalvageMaxCount; n++)
                    if (Math.Abs(value - o.Base * n) <= tol) res.Add(new SigMatch { Names = o.Name, Base = o.Base, Count = n, Color = SalvageColor });
            return res.OrderBy(m => m.Count).ToList();
        }

        // ---------- Поиск: английское, русское название и транскрипция (как в Android) ----------

        public static bool Matches(Ore o, string query)
        {
            var q = Norm(query);
            if (q.Length == 0) return true;
            var names = new[] { o.Name, o.Id }.Concat(o.Aliases).ToArray();
            if (names.Any(n => Norm(n).Contains(q))) return true;
            var sq = Skeleton(q);
            return q.Length >= 4 && sq.Length >= 3 && names.Any(n => Skeleton(Norm(n)).StartsWith(sq, StringComparison.Ordinal));
        }

        static string Norm(string s) => new string(s.ToLowerInvariant().Replace('ё', 'е').Where(char.IsLetterOrDigit).ToArray());

        static readonly Dictionary<char, string> Cyr = new Dictionary<char, string>
        {
            ['а'] = "a", ['б'] = "b", ['в'] = "v", ['г'] = "g", ['д'] = "d", ['е'] = "e", ['ж'] = "zh", ['з'] = "z", ['и'] = "i", ['й'] = "i",
            ['к'] = "k", ['л'] = "l", ['м'] = "m", ['н'] = "n", ['о'] = "o", ['п'] = "p", ['р'] = "r", ['с'] = "s", ['т'] = "t", ['у'] = "u",
            ['ф'] = "f", ['х'] = "h", ['ц'] = "ts", ['ч'] = "ch", ['ш'] = "sh", ['щ'] = "sch", ['ъ'] = "", ['ы'] = "i", ['ь'] = "", ['э'] = "e",
            ['ю'] = "yu", ['я'] = "ya",
        };

        internal static string Skeleton(string s)
        {
            var sb = new StringBuilder();
            foreach (var ch in s) sb.Append(Cyr.TryGetValue(ch, out var l) ? l : ch.ToString());
            var lat = sb.ToString().Replace("qu", "kv").Replace("q", "k").Replace("ph", "f").Replace("x", "ks")
                .Replace("c", "k").Replace("w", "v").Replace("j", "dzh").Replace("y", "i");
            var cons = lat.Where(c => "aeiou".IndexOf(c) < 0).ToArray();
            var outp = new StringBuilder();
            for (int i = 0; i < cons.Length; i++) if (i == 0 || cons[i] != cons[i - 1]) outp.Append(cons[i]);
            return outp.ToString();
        }
    }

    /** Код набора руд «XXX-XXX-XXX» — тот же, что во вкладке «Сигнатуры» на телефоне (Android и iPhone). */
    static class OreCode
    {
        const string ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
        const int DATA = 8;

        static int Check(IList<int> v) { int s = 0; for (int i = 0; i < v.Count; i++) s += (2 * i + 1) * v[i]; return s % 32; }

        public static string Encode(IEnumerable<string> ids)
        {
            ulong mask = 0;
            foreach (var id in ids) { int i = Array.IndexOf(OreData.CodeOrder, id); if (i >= 0) mask |= 1UL << i; }
            var v = new List<int>();
            for (int k = DATA - 1; k >= 0; k--) v.Add((int)((mask >> (5 * k)) & 31));
            v.Add(Check(v));
            var s = new string(v.Select(x => ABC[x]).ToArray());
            return s.Substring(0, 3) + "-" + s.Substring(3, 3) + "-" + s.Substring(6, 3);
        }

        /** null — опечатка или не тот формат. */
        public static List<string> Decode(string code)
        {
            var s = new string(code.ToUpperInvariant().Where(char.IsLetterOrDigit).ToArray()).Replace('O', '0').Replace('I', '1').Replace('L', '1');
            if (s.Length != DATA + 1) return null;
            var v = s.Select(c => ABC.IndexOf(c)).ToList();
            if (v.Any(x => x < 0) || Check(v.Take(DATA).ToList()) != v[DATA]) return null;
            ulong mask = 0;
            foreach (var x in v.Take(DATA)) mask = (mask << 5) | (uint)x;
            return OreData.CodeOrder.Where((id, i) => (mask & (1UL << i)) != 0).ToList();
        }
    }
}
