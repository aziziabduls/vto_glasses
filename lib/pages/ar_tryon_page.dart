import 'package:flutter/material.dart';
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
              height: 180,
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
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      child: DecoratedBox(
                        decoration: BoxDecoration(
                          color: Colors.white.withOpacity(0.1),
                          borderRadius: BorderRadius.circular(16),
                          border: Border.all(
                            color:
                                isActive ? Colors.purpleAccent : Colors.white24,
                            width: isActive ? 2 : 1,
                          ),
                        ),
                        child: Center(
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.remove_red_eye,
                                  color: Colors.white,
                                  size: isActive ? 40 : 32),
                              const SizedBox(height: 8),
                              Text(
                                item['label'] ?? 'Glasses',
                                style: TextStyle(
                                  color: Colors.white,
                                  fontSize: isActive ? 16 : 14,
                                  fontWeight: FontWeight.w600,
                                ),
                              ),
                            ],
                          ),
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
