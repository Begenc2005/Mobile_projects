import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';

import '../core/store.dart';
import 'theme.dart';

/// Profile avatar: photo if set, otherwise the emoji on an accent gradient.
class ProfileAvatar extends StatelessWidget {
  final double size;
  const ProfileAvatar({super.key, this.size = 64});

  static String? _cacheKey;
  static Uint8List? _cache;

  static Uint8List? bytes(String b64) {
    if (b64.isEmpty) return null;
    if (_cacheKey == b64) return _cache;
    try {
      _cache = base64Decode(b64);
      _cacheKey = b64;
      return _cache;
    } catch (_) {
      return null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final st = StoreScope.of(context).settings;
    final img = bytes(st.profilePhoto);
    return AnimatedContainer(
      duration: const Duration(milliseconds: 300),
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [kAccentLight, kAccentDeep],
        ),
        boxShadow: [
          BoxShadow(
              color: kAccent.withValues(alpha: 0.35), blurRadius: size * 0.25)
        ],
        image: img == null
            ? null
            : DecorationImage(image: MemoryImage(img), fit: BoxFit.cover),
      ),
      alignment: Alignment.center,
      child: img == null
          ? Text(st.profileEmoji, style: TextStyle(fontSize: size * 0.46))
          : null,
    );
  }
}
