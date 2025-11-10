import 'package:flutter/material.dart';
import 'package:flutter_3d_controller/flutter_3d_controller.dart';
import 'package:vto_glasses/ar_channel.dart';

class ARTryOnPage extends StatefulWidget {
  const ARTryOnPage(
      {super.key, required this.glassesList, this.initialIndex = 0});

  final List<Map<String, String>> glassesList;
  final int initialIndex;

  @override
  State<ARTryOnPage> createState() => _ARTryOnPageState();
}

class _ARTryOnPageState extends State<ARTryOnPage> {
  late final PageController _pageController;
  late int _currentIndex;

  @override
  void initState() {
    super.initState();
    _currentIndex = widget.initialIndex;
    _pageController =
        PageController(viewportFraction: 0.7, initialPage: _currentIndex);
    // Start AR inside embedded view with initial model
    final data = widget.glassesList[_currentIndex];
    final scale = double.tryParse(data['scale'] ?? '');
    ARChannel.startARInView(
      objAsset: data['obj']!,
      texAsset: data['tex']!,
      scale: scale,
    );
  }

  @override
  void dispose() {
    _pageController.dispose();
    super.dispose();
  }

  Future<void> _onIndexChanged(int index) async {
    if (index == _currentIndex) return;
    setState(() {
      _currentIndex = index;
    });
    final data = widget.glassesList[_currentIndex];
    final scale = double.tryParse(data['scale'] ?? '');
    await ARChannel.changeGlasses(
      objAsset: data['obj']!,
      texAsset: data['tex']!,
      scale: scale,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      extendBodyBehindAppBar: true,
      appBar: AppBar(
        title: const Text('Try On Glasses'),
        backgroundColor: Colors.transparent,
        foregroundColor: Colors.white,
      ),
      body: Stack(
        children: [
          // Embedded native AR view
          const Positioned.fill(
            child: AndroidView(
              viewType: 'augmented_faces_view',
            ),
          ),
          // Bottom carousel like Instagram filters
          Align(
            alignment: Alignment.bottomCenter,
            child: Container(
              height: 100,
              decoration: const BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.bottomCenter,
                  end: Alignment.topCenter,
                  colors: [Colors.black87, Colors.transparent],
                ),
              ),
              padding: const EdgeInsets.only(bottom: 24),
              child: PageView.builder(
                controller: _pageController,
                onPageChanged: _onIndexChanged,
                itemCount: widget.glassesList.length,
                itemBuilder: (context, index) {
                  final item = widget.glassesList[index];
                  final isActive = index == _currentIndex;
                  return AnimatedScale(
                    scale: isActive ? 1.0 : 0.9,
                    duration: const Duration(milliseconds: 200),
                    child: DecoratedBox(
                      decoration: BoxDecoration(
                        color: Colors.white,
                        borderRadius: BorderRadius.circular(16),
                        border: Border.all(
                          color:
                              isActive ? Colors.purpleAccent : Colors.white24,
                          width: isActive ? 2 : 1,
                        ),
                      ),
                      child: Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 10),
                        child: Row(
                          spacing: 6,
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            // Icon(
                            //   Icons.remove_red_eye,
                            //   color: Colors.white,
                            //   size: isActive ? 40 : 32,
                            // ),
                            Container(
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(8),
                                color: Colors.grey[200],
                              ),
                              height: 60,
                              width: 60,
                              child: Flutter3DViewer.obj(
                                // src: 'assets/flutter_dash.obj',
                                src: item['obj']!,
                                scale: 7,
                                // Initial scale of obj model
                                cameraX: 0,
                                // Initial cameraX position of obj model
                                cameraY: 1,
                                //Initial cameraY position of obj model
                                cameraZ: 10,
                                //Initial cameraZ position of obj model
                                //This callBack will return the loading progress value between 0 and 1.0
                                onProgress: (double progressValue) {
                                  debugPrint(
                                      'model loading progress : $progressValue');
                                },
                                //This callBack will call after model loaded successfully and will return model address
                                onLoad: (String modelAddress) {
                                  debugPrint('model loaded : $modelAddress');
                                },
                                //this callBack will call when model failed to load and will return failure erro
                                onError: (String error) {
                                  debugPrint('model failed to load : $error');
                                },
                              ),
                            ),
                            Column(
                              mainAxisAlignment: MainAxisAlignment.center,
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  item['label'] ?? 'Glasses',
                                  style: TextStyle(
                                    color: Colors.black,
                                    fontSize: isActive ? 16 : 14,
                                    // fontWeight: FontWeight.w600,
                                  ),
                                ),
                                Text(
                                  item['price'] ?? '',
                                  style: TextStyle(
                                    color: Colors.black,
                                    fontSize: isActive ? 16 : 14,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ],
                            )
                          ],
                        ),
                      ),
                    ),
                  );
                },
              ),
            ),
          ),
        ],
      ),
    );
  }
}
