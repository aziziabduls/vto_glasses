import 'dart:io';

import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';

class ARChannel {
  static const MethodChannel _channel =
      MethodChannel('com.optimind.vto_glasses/ar_channel');

  static Future<void> startARWithAssets() async {
    try {
      final dir = await getTemporaryDirectory();

      final objData = await rootBundle.load('assets/models/glasses.obj');
      final objFile = File('${dir.path}/glasses.obj');
      await objFile.writeAsBytes(objData.buffer.asUint8List());

      final texData = await rootBundle.load('assets/models/trigrid.png');
      final texFile = File('${dir.path}/trigrid.png');
      await texFile.writeAsBytes(texData.buffer.asUint8List());

      await _channel.invokeMethod('startAR', {
        'objPath': objFile.path,
        'texPath': texFile.path,
      });
    } catch (e) {
      print('Error launching AR: $e');
    }
  }

  static Future<void> startARWithModel({
    required String objAsset,
    required String texAsset,
    double? scale,
  }) async {
    try {
      final dir = await getTemporaryDirectory();
      final objData = await rootBundle.load(objAsset);
      final texData = await rootBundle.load(texAsset);
      final objFile = File('${dir.path}/glasses_initial.obj');
      final texFile = File('${dir.path}/trigrid_initial.png');
      await objFile.writeAsBytes(objData.buffer.asUint8List());
      await texFile.writeAsBytes(texData.buffer.asUint8List());

      await _channel.invokeMethod('startAR', {
        'objPath': objFile.path,
        'texPath': texFile.path,
        if (scale != null) 'scale': scale,
      });
    } catch (e) {
      print('Error launching AR (custom model): $e');
    }
  }

  static Future<void> startARInView({
    required String objAsset,
    required String texAsset,
    double? scale,
  }) async {
    try {
      final dir = await getTemporaryDirectory();
      final objData = await rootBundle.load(objAsset);
      final texData = await rootBundle.load(texAsset);
      final objFile = File('${dir.path}/glasses_view_initial.obj');
      final texFile = File('${dir.path}/trigrid_view_initial.png');
      await objFile.writeAsBytes(objData.buffer.asUint8List());
      await texFile.writeAsBytes(texData.buffer.asUint8List());

      await _channel.invokeMethod('initARInView', {
        'objPath': objFile.path,
        'texPath': texFile.path,
        if (scale != null) 'scale': scale,
      });
    } catch (e) {
      print('Error initializing AR in view: $e');
    }
  }

  static Future<void> changeGlasses(
      {required String objAsset,
      required String texAsset,
      double? scale}) async {
    try {
      final dir = await getTemporaryDirectory();
      final objData = await rootBundle.load(objAsset);
      final texData = await rootBundle.load(texAsset);
      final objFile = File('${dir.path}/glasses_current.obj');
      final texFile = File('${dir.path}/trigrid_current.png');
      await objFile.writeAsBytes(objData.buffer.asUint8List());
      await texFile.writeAsBytes(texData.buffer.asUint8List());
      await _channel.invokeMethod('changeGlasses', {
        'objPath': objFile.path,
        'texPath': texFile.path,
        if (scale != null) 'scale': scale,
      });
    } catch (e) {
      print('Error changing glasses: $e');
    }
  }
}
