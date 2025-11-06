import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';

// (Asumsikan kelas RichTextSegment sudah dibuat di atas atau di file yang sama)

// 1. Model Data untuk setiap bagian teks
class RichTextSegment {
  final String text;
  final TextStyle? style;
  final VoidCallback? onTap; // Fungsi yang dipanggil saat diklik (opsional)

  RichTextSegment({
    required this.text,
    this.style,
    this.onTap,
  });
}

// 2. Widget yang bisa digunakan kembali (Reusable)
class CustomRichText extends StatelessWidget {
  final List<RichTextSegment> segments;
  final TextStyle? defaultTextStyle;
  final TextAlign textAlign;

  const CustomRichText({
    super.key,
    required this.segments,
    this.defaultTextStyle,
    this.textAlign = TextAlign.start,
  });

  @override
  Widget build(BuildContext context) {
    // Tentukan gaya teks dasar jika tidak disediakan
    final baseStyle = defaultTextStyle ??
        const TextStyle(
          color: Colors.black,
          fontSize: 14,
          height: 1.5,
        );

    return RichText(
      textAlign: textAlign,
      text: TextSpan(
        style: baseStyle,
        children: segments.map((segment) {
          // Jika ada fungsi onTap, buat recognizer untuk membuatnya clickable
          if (segment.onTap != null) {
            return TextSpan(
              text: segment.text,
              style: baseStyle.merge(segment.style).copyWith(
                    // Style default untuk link jika tidak disediakan
                    color: segment.style?.color ?? Colors.blue,
                    fontWeight: segment.style?.fontWeight ?? FontWeight.bold,
                  ),
              recognizer: TapGestureRecognizer()..onTap = segment.onTap,
            );
          } else {
            // Jika tidak ada onTap, itu adalah teks biasa
            return TextSpan(
              text: segment.text,
              style: baseStyle.merge(segment.style),
            );
          }
        }).toList(),
      ),
    );
  }
}
