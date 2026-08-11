# Connected motorcycle app research

Research date: 2026-08-12

## Product comparison

### Honda RoadSync

Honda RoadSync connects a compatible motorcycle and smartphone over Bluetooth. Its primary purpose is safer access to phone functions while riding through the motorcycle's controls and, where supported, a headset and voice control.

Officially documented capabilities include:

- turn-by-turn navigation;
- calls and message notifications;
- music control;
- weather information; and
- operation through compatible handlebar switches and motorcycle displays.

RoadSync is primarily an infotainment and navigation companion. It is not presented as a general maintenance-history or ownership-cost system.

Sources:

- [Honda RoadSync introduction](https://global.honda/en/motorcycle-aftersales/plusone/202603.html)
- [Honda RoadSync technology overview](https://global.honda/en/tech/Honda_RoadSync/)
- [Honda RoadSync FAQ](https://global.honda/en/voice-control-system/en-top/faq.html)
- [Honda Philippines ADV160 RoadSync announcement](https://www.hondaph.com/motorcycle/news/experience-the-suv-pride-with-the-adv160)

### Yamaha Y-Connect

Yamaha Y-Connect pairs a compatible motorcycle's Communication Control Unit with a smartphone over Bluetooth. Its feature set overlaps more directly with motorcycle ownership tracking.

Officially documented capabilities vary by model and include:

- fuel-consumption summaries by day, month, and year;
- engine-oil recommendations based on distance and elapsed time, with editable timing;
- last connected parking location;
- malfunction notifications for faults that generate an error code;
- automatic riding logs and route history;
- dashboard information and phone notifications;
- turn-by-turn navigation on supported displays; and
- mileage and economy rankings.

Y-Connect requires a compatible Yamaha with a CCU, a Yamaha Motor ID, Bluetooth, and location services. Some features send data to Yamaha services, and GPS/Bluetooth use can increase phone battery consumption.

Sources:

- [Yamaha Y-Connect overview](https://global.yamaha-motor.com/business/mc/connectivity/yconnect/yrc.html)
- [Yamaha maintenance recommendations](https://global.yamaha-motor.com/business/mc/connectivity/yconnect/maintenance_sccu/)
- [Yamaha turn-by-turn navigation](https://global.yamaha-motor.com/business/mc/connectivity/yconnect/iceg/tbt_navi/)
- [Yamaha Y-Connect setup](https://global.yamaha-motor.com/business/mc/connectivity/yconnect/tutorial_lc/)
- [Yamaha Y-Connect privacy notice](https://global.yamaha-motor.com/privacy/yamaha-motor-id/y-connect/privacy-policy/y-connect_privacy_policy_4.0.4_en.html)

## Implications for MotoCare

MotoCare already covers the most transferable Y-Connect ideas without limiting users to one manufacturer: fuel history, editable maintenance schedules, reminders, issues, expenses, odometer history, and ownership reports.

The strongest future improvements would be:

1. Add a manual trip log with distance, purpose, and notes. Keep GPS route recording out of scope unless the offline privacy policy and permission model are deliberately changed.
2. Add an optional diagnostic or fault-code field to issue records. Do not claim to diagnose the motorcycle or automatically interpret roadworthiness.
3. Improve fuel-efficiency trends with monthly comparisons and clear full-tank methodology.
4. Let users record a text-only parking place or landmark. Avoid background location and online maps under the current privacy contract.
5. Keep maintenance intervals editable, as Yamaha itself supports user-set recommendation timing and model-specific manuals remain authoritative.

## Integration assessment

No public third-party API or supported data-export integration was found in the reviewed official documentation. A direct RoadSync or Y-Connect sync should therefore not be promised or reverse-engineered. It would also introduce manufacturer accounts, network access, Bluetooth/location permissions, and new privacy obligations that conflict with MotoCare's current offline-first product scope.

The recommended direction is to borrow the best workflow ideas while keeping MotoCare manufacturer-neutral, manual, private, and fully usable without connected-bike hardware.
