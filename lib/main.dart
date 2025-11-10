import 'package:animated_text_kit/animated_text_kit.dart';
import 'package:flutter/material.dart';
import 'package:vto_glasses/custom_richtext.dart';
import 'package:vto_glasses/pages/ar_tryon_page.dart';

void main() {
  runApp(const MyApp());
}

class MyApp extends StatelessWidget {
  const MyApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Flutter Demo',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.deepPurple),
        fontFamily: 'sf-pro-rounded',
      ),
      home: const MyHomePage(title: 'Virtual Try-On Glasses'),
    );
  }
}

class MyHomePage extends StatefulWidget {
  const MyHomePage({super.key, required this.title});

  final String title;

  @override
  State<MyHomePage> createState() => _MyHomePageState();
}

class _MyHomePageState extends State<MyHomePage> {
  // Tambah list dummy model
  final List<Map<String, String>> glassesList = [
    {
      'obj': 'assets/models/glasses2.obj',
      'tex': 'assets/models/trigrid1.png',
      'label': 'Glasses 1',
      'price': 'IDR 373.378',
    },
    {
      'obj': 'assets/models/glasses1.obj',
      'tex': 'assets/models/trigrid2.png',
      'label': 'Glasses 2',
      'price': 'IDR 450.000',
    }
  ];

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      extendBody: true,
      extendBodyBehindAppBar: true,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        // title: Text(widget.title),
      ),
      body: Center(
        child: Stack(
          children: [
            Image.asset(
              "assets/images/VTO_Hero_Banner_xs.webp",
              width: MediaQuery.of(context).size.width,
              height: MediaQuery.of(context).size.height,
              fit: BoxFit.cover,
            ),
            Positioned(
              bottom: 20,
              right: 16,
              left: 16,
              child: SizedBox(
                width: double.infinity,
                child: Column(
                  spacing: 10,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SizedBox(
                      height: 60,
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            "Virtual Try On ",
                            style: TextStyle(
                              fontSize: 32,
                              wordSpacing: -2,
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          DefaultTextStyle(
                            style: const TextStyle(
                              fontSize: 42.0,
                            ),
                            child: AnimatedTextKit(
                              repeatForever: true,
                              animatedTexts: [
                                RotateAnimatedText('👓'),
                                RotateAnimatedText('🕶️'),
                                RotateAnimatedText('🥽'),
                              ],
                              onTap: () {},
                            ),
                          ),
                        ],
                      ),
                    ),
                    Text(
                      "Experience our latest collection of eyewear with our Virtual Try-On feature. See how different styles look on you in real-time using augmented reality technology.",
                      style: TextStyle(
                        fontSize: 18,
                        color: Colors.black45,
                      ),
                    ),
                    SizedBox(height: 8),
                    SizedBox(
                      width: double.infinity,
                      child: ElevatedButton(
                        style: ButtonStyle(
                          backgroundColor: WidgetStatePropertyAll(Colors.black),
                          elevation: WidgetStatePropertyAll(20),
                          enableFeedback: true,
                          foregroundColor: WidgetStatePropertyAll(Colors.white),
                          shadowColor: WidgetStatePropertyAll(Colors.black),
                          padding: WidgetStatePropertyAll(
                            EdgeInsetsDirectional.symmetric(vertical: 20),
                          ),
                          textStyle: WidgetStatePropertyAll(
                            TextStyle(
                              fontSize: 18,
                            ),
                          ),
                        ),
                        onPressed: () async {
                          Navigator.of(context).push(
                            MaterialPageRoute(
                              builder: (_) => ARTryOnPage(
                                glassesList: glassesList,
                                initialIndex: 0,
                              ),
                            ),
                          );
                        },
                        child: const Text('Start AR Glasses'),
                      ),
                    ),
                    SizedBox(height: 12),
                    SizedBox(
                      width: double.infinity,
                      child: CustomRichText(
                        textAlign: TextAlign.center,
                        defaultTextStyle: const TextStyle(
                          fontSize: 12,
                          color: Colors.black45,
                          fontFamily: 'sf-pro-rounded',
                        ),
                        segments: [
                          RichTextSegment(
                            text:
                                'With the use of this Virtual Try-On feature, you agree to our ',
                          ),
                          RichTextSegment(
                            text: 'Terms & Conditions',
                            style: TextStyle(
                              color: Colors.purple.shade300,
                              // fontWeight: FontWeight.w900,
                              // decoration: TextDecoration.underline,
                            ),
                            onTap: () {
                              ScaffoldMessenger.of(context).showSnackBar(
                                const SnackBar(
                                    content:
                                        Text('Syarat & Ketentuan dibuka!')),
                              );
                            },
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
