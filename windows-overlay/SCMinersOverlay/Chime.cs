using System;
using System.IO;
using System.Media;

namespace SCMinersOverlay
{
    /**
     * Короткий двухтоновый сигнал «нашлась нужная руда». WAV собирается в памяти — файлов рядом с exe
     * не нужно. Играет асинхронно и не трогает фокус игры.
     */
    static class Chime
    {
        static SoundPlayer player;

        public static void Play()
        {
            try
            {
                if (player == null) { player = new SoundPlayer(new MemoryStream(Wave())); player.Load(); }
                player.Play();
            }
            catch { /* нет звукового устройства — молча */ }
        }

        static byte[] Wave()
        {
            const int rate = 44100;
            // (частота, длительность в мс): «динь-дон» вверх, как подтверждение
            var notes = new[] { (880.0, 90), (0.0, 25), (1318.5, 160) };
            int total = 0;
            foreach (var n in notes) total += rate * n.Item2 / 1000;
            var ms = new MemoryStream();
            var w = new BinaryWriter(ms);
            w.Write(new[] { (byte)'R', (byte)'I', (byte)'F', (byte)'F' }); w.Write(36 + total * 2);
            w.Write(new[] { (byte)'W', (byte)'A', (byte)'V', (byte)'E', (byte)'f', (byte)'m', (byte)'t', (byte)' ' });
            w.Write(16); w.Write((short)1); w.Write((short)1); w.Write(rate); w.Write(rate * 2); w.Write((short)2); w.Write((short)16);
            w.Write(new[] { (byte)'d', (byte)'a', (byte)'t', (byte)'a' }); w.Write(total * 2);
            foreach (var (f, dur) in notes)
            {
                int len = rate * dur / 1000;
                for (int i = 0; i < len; i++)
                {
                    double t = (double)i / rate;
                    // мягкая атака 5 мс и экспоненциальное затухание — без щелчков
                    double env = Math.Min(1, i / (rate * 0.005)) * Math.Exp(-4.0 * i / len) * Math.Min(1, (len - i) / (rate * 0.005));
                    double s = f > 0 ? (Math.Sin(2 * Math.PI * f * t) + 0.25 * Math.Sin(4 * Math.PI * f * t)) / 1.25 : 0;
                    w.Write((short)(s * env * 0.45 * short.MaxValue));
                }
            }
            w.Flush();
            return ms.ToArray();
        }
    }
}
