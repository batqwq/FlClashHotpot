import 'dart:async';

import 'package:fl_clash/common/common.dart';
import 'package:fl_clash/plugins/hotspot.dart';
import 'package:fl_clash/ui/icons/icons.dart';
import 'package:fl_clash/views/hotspot.dart';
import 'package:fl_clash/widgets/widgets.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import 'card.dart';

class HotspotCard extends StatefulWidget {
  const HotspotCard({super.key});

  @override
  State<HotspotCard> createState() => _HotspotCardState();
}

class _HotspotCardState extends State<HotspotCard> with WidgetsBindingObserver {
  StreamSubscription<HotspotSnapshot>? _subscription;
  Timer? _retryTimer;
  HotspotSnapshot? _snapshot = hotspotManager.lastQuickSnapshot;
  var _busy = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _subscribe();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _retryTimer?.cancel();
    unawaited(_subscription?.cancel());
    _subscription = null;
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed &&
        (_subscription == null || _snapshot == null)) {
      _subscribe();
    }
  }

  void _subscribe() {
    if (!hotspotManager.isSupported) {
      return;
    }
    _retryTimer?.cancel();
    _retryTimer = null;
    unawaited(_subscription?.cancel());
    _subscription = hotspotManager.watchQuickState().listen(
      (snapshot) {
        if (!mounted || _snapshot == snapshot) {
          return;
        }
        setState(() => _snapshot = snapshot);
      },
      onError: (Object _) => _scheduleRetry(),
      onDone: _scheduleRetry,
    );
  }

  void _scheduleRetry() {
    unawaited(_subscription?.cancel());
    _subscription = null;
    if (!mounted ||
        !hotspotManager.isSupported ||
        _retryTimer?.isActive == true) {
      return;
    }
    _retryTimer = Timer(const Duration(seconds: 1), () {
      if (mounted) {
        _subscribe();
      }
    });
  }

  Future<void> _runAction(Future<void> Function() action) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await action();
    } catch (error) {
      if (mounted) {
        final message = error is PlatformException
            ? (error.message ?? error.code)
            : error.toString();
        dialogs.showBanner(message, level: BannerLevel.error);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final localizations = context.appLocalizations;
    void openSettings() {
      pushNestedPage<void>(context, const HotspotView());
    }

    final snapshot = _snapshot;
    final ready = snapshot?.supported == true && !_busy;
    final wifi = snapshot?.systemHotspotActive ?? false;
    final usb = snapshot?.usbTetheringActive ?? false;
    final mac =
        snapshot?.macWiredMode == true ||
        snapshot?.ncmTetheringActive == true;
    final macSupported = snapshot?.ncmSupported ?? false;
    Widget toggle({
      required Glyph glyph,
      required String title,
      required bool value,
      required bool enabled,
      required Future<void> Function(bool) action,
    }) => DashboardSwitchRow(
      glyph: glyph,
      title: title,
      value: value,
      onChanged: enabled ? (value) => _runAction(() => action(value)) : null,
      onTap: enabled ? () => _runAction(() => action(!value)) : null,
      iconSize: 32,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      radius: AppCorner.md,
    );

    return DashboardCard(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        spacing: 12,
        children: [
          PressSurface(
            fill: Colors.transparent,
            shape: AppShape.sm,
            onPressed: openSettings,
            child: SizedBox(
              height: 44,
              child: Center(
                child: DashboardCardHeader(
                  glyph: AppGlyphs.wifi,
                  title: localizations.vpnHotspot,
                  chevron: true,
                ),
              ),
            ),
          ),
          Column(
            spacing: 6,
            children: [
              toggle(
                glyph: AppGlyphs.wifi,
                title: localizations.hotspotWifiTethering,
                value: wifi,
                enabled: ready,
                action: (value) async {
                  await hotspotManager.setSystemTetheringEnabled(
                    'wifi',
                    value,
                  );
                },
              ),
              toggle(
                glyph: AppGlyphs.link,
                title: localizations.hotspotUsbTethering,
                value: usb,
                enabled: ready && !mac,
                action: (value) async {
                  await hotspotManager.setSystemTetheringEnabled(
                    'usb',
                    value,
                  );
                },
              ),
              toggle(
                glyph: AppGlyphs.connections,
                title: localizations.hotspotMacWiredMode,
                value: mac,
                enabled: ready && (mac || (macSupported && !usb)),
                action: hotspotManager.setMacWiredMode,
              ),
            ],
          ),
        ],
      ),
    );
  }
}
