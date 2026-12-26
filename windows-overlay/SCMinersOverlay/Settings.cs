using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Text;

namespace SCMinersOverlay
{
    /** Положение и вид табло для одного корабля: у Prospector, MOLE, Golem и Hyūn HUD устроен по-разному. */
    [DataContract]
    sealed class Profile
    {
        [DataMember] public string Name = "Prospector";
        [DataMember] public string Monitor = "";     // DeviceName экрана; пусто — основной
        [DataMember] public double X = 0.70;          // левый верхний угол табло в долях экрана
        [DataMember] public double Y = 0.62;
        [DataMember] public int Scale = 100;          // %
        [DataMember] public int Background = 35;      // непрозрачность подложки, %
        [DataMember] public int Opacity = 85;         // непрозрачность всего табло, %
        [DataMember] public int Rocks = 6;            // столбцы «×1 … ×N» камней
        [DataMember] public bool Transposed;          // руды столбцами
        public Profile Copy(string name) { var p = (Profile)MemberwiseClone(); p.Name = name; return p; }
    }

    [DataContract]
    sealed class Settings
    {
        [DataMember] public List<string> Ores = new List<string> { "quantainium", "taranite", "bexalite", "gold", "laranite", "agricium" };
        [DataMember] public bool Salvage;
        [DataMember] public bool Russian;
        [DataMember] public bool Visible = true;
        [DataMember] public int Active;
        [DataMember] public List<Profile> Profiles = new List<Profile>();
        // «Выключено», а не «включено»: в старом файле поля нет, и распознавание тогда работает
        [DataMember] public bool SignatureOff;
        [DataMember] public bool SaveCaptures;
        [DataMember] public bool SoundOff;        // звук, когда прочитанная сигнатура — из выбранных руд
        [DataMember] public bool ClusterLimitOff; // не обрезать «×N» по размеру скоплений
        // какие профили по умолчанию уже предлагались: в старом файле поля нет (0) — тогда добавляем новые корабли один раз
        [DataMember] public int ProfilesVersion = CurrentProfilesVersion;
        const int CurrentProfilesVersion = 1;

        public Profile Current
        {
            get
            {
                if (Profiles.Count == 0) Profiles.AddRange(Defaults());
                if (Active < 0 || Active >= Profiles.Count) Active = 0;
                return Profiles[Active];
            }
        }

        static IEnumerable<Profile> Defaults()
        {
            yield return new Profile { Name = "Prospector", X = 0.68, Y = 0.60 };
            yield return new Profile { Name = "MOLE", X = 0.68, Y = 0.66 };
            yield return new Profile { Name = "Golem", X = 0.66, Y = 0.58 };
            yield return Hyun();
            yield return new Profile { Name = "ROC", X = 0.70, Y = 0.55, Rocks = 4 };
        }

        static Profile Hyun() => new Profile { Name = "Hyūn", X = 0.68, Y = 0.60 };

        /** Корабли, появившиеся после первого запуска, — в конец списка профилей, один раз (удалённый не возвращается). */
        void AddNewProfiles()
        {
            if (ProfilesVersion < 1 && Profiles.Count > 0 && !Profiles.Exists(p => p.Name.StartsWith("Hy", StringComparison.OrdinalIgnoreCase)))
                Profiles.Add(Hyun());
            ProfilesVersion = CurrentProfilesVersion;
        }

        static string Dir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "SCMinersOverlay");
        public static string PathForCheck => FilePath;
        static string FilePath => Path.Combine(Dir, "settings.json");

        public static Settings Load()
        {
            try
            {
                if (File.Exists(FilePath))
                    using (var f = File.OpenRead(FilePath))
                    {
                        var s = (Settings)new DataContractJsonSerializer(typeof(Settings)).ReadObject(f);
                        if (s.Ores == null) s.Ores = new List<string>();
                        if (s.Profiles == null) s.Profiles = new List<Profile>();
                        s.AddNewProfiles();
                        return s;
                    }
            }
            catch { /* повреждённый файл — начинаем с умолчаний */ }
            return new Settings();
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Dir);
                using (var ms = new MemoryStream())
                {
                    using (var w = JsonReaderWriterFactory.CreateJsonWriter(ms, Encoding.UTF8, false, true))
                        new DataContractJsonSerializer(typeof(Settings)).WriteObject(w, this);
                    File.WriteAllBytes(FilePath, ms.ToArray());
                }
            }
            catch { }
        }
    }
}
