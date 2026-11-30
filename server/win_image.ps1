param(
    [Parameter(Mandatory=$true)][string]$InputPath,
    [Parameter(Mandatory=$true)][string]$SharpOutPath,
    [Parameter(Mandatory=$true)][string]$BlurOutPath,
    [int]$BlurRadius = 16
)

Add-Type -AssemblyName System.Drawing

$blurCode = @"
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

public class FastImg {
    public static void Process(string inPath, string sharpPath, string blurPath, int radius) {
        using (var src = new Bitmap(inPath)) {
            int maxW = 1280;
            int maxH = 750;
            double ratio = Math.Max((double)maxW / src.Width, (double)maxH / src.Height);
            int w = Math.Max(1024, (int)Math.Round(src.Width * ratio));
            int h = Math.Max(600, (int)Math.Round(src.Height * ratio));
            if (w > 1440) { h = (int)Math.Round(h * (1440.0 / w)); w = 1440; }

            using (var resized = new Bitmap(w, h, PixelFormat.Format32bppArgb)) {
                using (var g = Graphics.FromImage(resized)) {
                    g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                    g.DrawImage(src, 0, 0, w, h);
                }
                SaveJpeg(resized, sharpPath, 88L);

                if (radius <= 0) {
                    SaveJpeg(resized, blurPath, 85L);
                    return;
                }

                // Downscale -> multi-pass box blur -> upscale for ultra-smooth fast blur
                int bw = Math.Max(160, w / 4);
                int bh = Math.Max(94, h / 4);
                using (var small = new Bitmap(bw, bh, PixelFormat.Format32bppArgb)) {
                    using (var gs = Graphics.FromImage(small)) {
                        gs.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBilinear;
                        gs.DrawImage(resized, 0, 0, bw, bh);
                    }
                    int r = Math.Max(1, Math.Min(12, radius / 2));
                    BoxBlur(small, r);
                    BoxBlur(small, r);
                    using (var blurred = new Bitmap(w, h, PixelFormat.Format32bppArgb)) {
                        using (var gb = Graphics.FromImage(blurred)) {
                            gb.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                            gb.DrawImage(small, 0, 0, w, h);
                        }
                        SaveJpeg(blurred, blurPath, 84L);
                    }
                }
            }
        }
    }

    private static void BoxBlur(Bitmap bmp, int r) {
        int w = bmp.Width, h = bmp.Height;
        var rect = new Rectangle(0, 0, w, h);
        var data = bmp.LockBits(rect, ImageLockMode.ReadWrite, PixelFormat.Format32bppArgb);
        int len = w * h * 4;
        byte[] src = new byte[len];
        byte[] tmp = new byte[len];
        Marshal.Copy(data.Scan0, src, 0, len);

        int div = r * 2 + 1;
        // Horizontal
        for (int y = 0; y < h; y++) {
            int row = y * w * 4;
            for (int x = 0; x < w; x++) {
                int b = 0, g = 0, rd = 0;
                for (int k = -r; k <= r; k++) {
                    int nx = Math.Max(0, Math.Min(w - 1, x + k));
                    int idx = row + nx * 4;
                    b += src[idx]; g += src[idx + 1]; rd += src[idx + 2];
                }
                int o = row + x * 4;
                tmp[o] = (byte)(b / div); tmp[o + 1] = (byte)(g / div); tmp[o + 2] = (byte)(rd / div); tmp[o + 3] = 255;
            }
        }
        // Vertical
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                int b = 0, g = 0, rd = 0;
                for (int k = -r; k <= r; k++) {
                    int ny = Math.Max(0, Math.Min(h - 1, y + k));
                    int idx = (ny * w + x) * 4;
                    b += tmp[idx]; g += tmp[idx + 1]; rd += tmp[idx + 2];
                }
                int o = (y * w + x) * 4;
                src[o] = (byte)(b / div); src[o + 1] = (byte)(g / div); src[o + 2] = (byte)(rd / div); src[o + 3] = 255;
            }
        }
        Marshal.Copy(src, 0, data.Scan0, len);
        bmp.UnlockBits(data);
    }

    private static void SaveJpeg(Bitmap bmp, string path, long quality) {
        ImageCodecInfo jpgEncoder = null;
        foreach (var codec in ImageCodecInfo.GetImageEncoders()) {
            if (codec.FormatID == ImageFormat.Jpeg.Guid) { jpgEncoder = codec; break; }
        }
        if (jpgEncoder != null) {
            var ep = new EncoderParameters(1);
            ep.Param[0] = new EncoderParameter(Encoder.Quality, quality);
            bmp.Save(path, jpgEncoder, ep);
        } else {
            bmp.Save(path, ImageFormat.Jpeg);
        }
    }
}
"@

Add-Type -TypeDefinition $blurCode -ReferencedAssemblies System.Drawing
[FastImg]::Process($InputPath, $SharpOutPath, $BlurOutPath, $BlurRadius)
Write-Output "OK"
