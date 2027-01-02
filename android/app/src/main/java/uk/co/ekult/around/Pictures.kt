package uk.co.ekult.around

/**
 * A line drawing of each type, 24 by 24, as in the icons of the bar. They show what kind of thing it is and never the sign of a company,
 * as those belong to them. A new type needs one: the tests say so.
 */
private val PICTURES: Map<String, String> = mapOf(
    "apple" to "M8 3h8a1 1 0 0 1 1 1v16a1 1 0 0 1 -1 1h-8a1 1 0 0 1 -1 -1v-16a1 1 0 0 1 1 -1zM11 18h2", // phone
    "windows" to "M5 6h14v9h-14zM2.5 18.5h19", // computer
    "samsung" to "M3 5h18v12h-18zM8 20.5h8M12 17v3.5", // television
    "xiaomi" to "M7 7h10v10h-10zM10 4v3M14 4v3M10 17v3M14 17v3M4 10h3M4 14h3M17 10h3M17 14h3", // chip
    "airplay" to "M7 16h-4v-11h18v11h-4M12 14l5 6h-10z", // screen to play on
    "logitech" to "M12 3a5.5 5.5 0 0 1 5.5 5.5v7a5.5 5.5 0 0 1 -11 0v-7a5.5 5.5 0 0 1 5.5 -5.5zM12 6.5v4", // mouse
    "hp" to "M7 8v-5h10v5M7 17h-4v-9h18v9h-4M7 14h10v7h-10z", // printer
    "surfacehub" to "M2.5 4h19v12h-19zM7 21l3 -5M17 21l-3 -5M6.5 12l3 -4 3 2.5 4.5 -4", // board
    "findhub" to "M12 21c-4 -4.6 -6.5 -8 -6.5 -11.2a6.5 6.5 0 0 1 13 0c0 3.2 -2.5 6.6 -6.5 11.2zM12 7.5a2.3 2.3 0 1 0 0.01 0", // pin
    "airtag" to "M12 3.5a8.5 8.5 0 1 0 0.01 0M12 7a5 5 0 1 0 0.01 0", // disc
    "tile" to "M7 5h10a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM8.5 7.3a1.2 1.2 0 1 0 0.01 0", // square tag
    "smarttag" to "M12 2.5c2.5 0 3.5 2 4.5 4.5l3 6.5a7 7 0 1 1 -15 0l3 -6.5c1 -2.5 2 -4.5 4.5 -4.5zM12 5.2a1.3 1.3 0 1 0 0.01 0", // drop-shaped tag
    "pebblebee" to "M12 3l8 4.5v9l-8 4.5l-8 -4.5v-9zM12 6.7a1.3 1.3 0 1 0 0.01 0", // honeycomb tag
    "fastpair" to "M4 11h16v5a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4zM8 11v-4a2 2 0 1 1 2.5 -2v6M16 11v-4a2 2 0 1 0 -2.5 -2v6M12 15.5h0.01", // earbuds in their case
    "chipolo" to "M12 8.5a6.5 6.5 0 1 0 0.01 0M12 2.3a2.7 2.7 0 1 0 0.01 0M12 11h0.01", // tag on a ring
    "hue" to "M9 17c0 -2.5 -3.5 -4 -3.5 -7.8a6.5 6.5 0 0 1 13 0c0 3.8 -3.5 5.3 -3.5 7.8zM9.5 19.5h5M10.5 22h3", // bulb
    "tuya" to "M3 11.5l9 -8 9 8M5.5 9.5v11h13v-11M10 20.5v-6h4v6", // house
    "shelly" to "M5 3h14v18h-14zM9 7h6v10h-6zM9 12h6", // switch
    "nanoleaf" to "M7.5 4.5h9l4.5 7.5 -4.5 7.5h-9l-4.5 -7.5zM3 12h18M7.5 4.5l9 15M16.5 4.5l-9 15", // panels
    "casambi" to "M12 2v6M5 15a7 7 0 0 1 14 0zM8 18.5l-1 2.5M12 18.5v2.5M16 18.5l1 2.5", // ceiling lamp
    "irobot" to "M12 3.5a8.5 8.5 0 1 0 0.01 0M12 7a2 2 0 1 0 0.01 0M5.5 15h13", // robot vacuum
    "shark" to "M19.5 3h-3l-4.5 12M6 15h9v5h-11v-2a3 3 0 0 1 2 -3", // vacuum
    "dyson" to "M12 2.5a6 6 0 1 0 0.01 0M12 14.5v6M8 20.5h8M12 8.5l3 -2.5M12 8.5l-3.7 -1M12 8.5l0.8 3.8", // fan
    "miele" to "M5 3h14v18h-14zM7.5 6h2M15 6h1.5M12 9.2a4.3 4.3 0 1 0 0.01 0", // washing machine
    "vzug" to "M4 4h16v16h-16zM7 11h10v6h-10zM7.5 7.5h0.01M10.5 7.5h0.01M16.5 7.5h0.01", // oven
    "jura" to "M4 9h13v5a5 5 0 0 1 -5 5h-3a5 5 0 0 1 -5 -5zM17 10.5h1.5a2.5 2.5 0 0 1 0 5h-1.7M8 6v-2.5M12.5 6v-2.5", // cup
    "weber" to "M3.5 10h17a8.5 6.5 0 0 1 -17 0zM8 16l-2.5 5.5M16 16l2.5 5.5M9 7c-1.2 -1.5 1.2 -2 0 -3.5M14.5 7c-1.2 -1.5 1.2 -2 0 -3.5", // grill
    "nuki" to "M5.5 11h13v9.5h-13zM8.5 11v-3.5a3.5 3.5 0 0 1 7 0v3.5M12 14.5v2.5", // lock
    "tedee" to "M7.5 8a4 4 0 1 0 0.01 0M11.5 12h10v3.5M17.5 12v2.5", // key
    "mower" to "M2.5 4h2.5l4.5 9h11v4.5h-2M8 13h-1.5v3M11 18h3.5M8.5 15.5a2.5 2.5 0 1 0 0.01 0M16.5 16a2 2 0 1 0 0.01 0", // mower
    "ruuvi" to "M9.5 13.5v-8.5a2.5 2.5 0 0 1 5 0v8.5a4.3 4.3 0 1 1 -5 0zM12 9v7.5", // thermometer
    "airpods" to "M6 4a3 3 0 0 1 3 3v11a1.5 1.5 0 0 1 -3 0v-8a3 3 0 0 1 0 -6zM18 4a3 3 0 0 0 -3 3v11a1.5 1.5 0 0 0 3 0v-8a3 3 0 0 0 0 -6z", // earbuds
    "sonos" to "M6 3h12v18h-12zM12 6.5h0.01M12 10.3a3.7 3.7 0 1 0 0.01 0", // speaker
    "bose" to "M4 15v-3a8 8 0 0 1 16 0v3M4 14h3.5v6h-3.5zM16.5 14h3.5v6h-3.5z", // headphones
    "harman" to "M6 8h12a4 4 0 0 1 0 8h-12a4 4 0 0 1 0 -8zM6 12h0.01M10 12h4M18 12h0.01", // portable speaker
    "marshall" to "M3 4h18v16h-18zM3 9h18M7 6.5h0.01M10 6.5h0.01M13 6.5h0.01M12 11.5a3 3 0 1 0 0.01 0", // amplifier
    "beo" to "M9 18v-13l11 -2v13M6.5 15.5a2.5 2.5 0 1 0 0.01 0M17.5 13.5a2.5 2.5 0 1 0 0.01 0", // note
    "bw" to "M8 2.5h8v19h-8zM12 4.7a1.3 1.3 0 1 0 0.01 0M12 9a2 2 0 1 0 0.01 0M12 15a2 2 0 1 0 0.01 0", // tower speaker
    "klipsch" to "M4 9h4l8 -5v16l-8 -5h-4zM19 9a4.2 4.2 0 0 1 0 6", // horn
    "nintendo" to "M6 6h12v12h-12zM6 6h-1a3 3 0 0 0 -3 3v6a3 3 0 0 0 3 3h1M18 6h1a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-1M4 10h0.01M20 14h0.01", // handheld console
    "xbox" to "M7 7h10a5 5 0 0 1 4.5 5l0.5 4.5a2.3 2.3 0 0 1 -4 1.5l-2.5 -3h-7l-2.5 3a2.3 2.3 0 0 1 -4 -1.5l0.5 -4.5a5 5 0 0 1 4.5 -5zM8 9.5v3M6.5 11h3M15 11.5h0.01M17 10h0.01", // gamepad
    "valve" to "M3 7h18v10h-5l-2.5 -3h-3l-2.5 3h-5z", // virtual glasses
    "lego" to "M3 10h18v9h-18zM6 10v-3h4v3M14 10v-3h4v3", // brick
    "garmin" to "M12 6.5a5.5 5.5 0 1 0 0.01 0M9 7l0.7 -4.5h4.6l0.7 4.5M9 17l0.7 4.5h4.6l0.7 -4.5M12 9.5v2.5l1.5 1.5", // watch
    "polar" to "M12 20l-7.5 -7.5a4.7 4.7 0 0 1 7.5 -5.5a4.7 4.7 0 0 1 7.5 5.5z", // heart
    "suunto" to "M2.5 19l6.5 -12 4 7 2.5 -4 6 9z", // mountain
    "oura" to "M12 7a7 7 0 1 0 0.01 0M9.5 7.4l-2 -2.4 2 -2.5h5l2 2.5 -2 2.4", // ring
    "meta" to "M6.5 10.3a3.7 3.7 0 1 0 0.01 0M17.5 10.3a3.7 3.7 0 1 0 0.01 0M10.2 13.5a2 2 0 0 1 3.6 0M2.8 13.5l1.2 -6.5M21.2 13.5l-1.2 -6.5", // glasses
    "gopro" to "M3 6h18v13h-18zM6 9h3M15 9a3.5 3.5 0 1 0 0.01 0", // camera
    "insta" to "M12 3a9 9 0 1 0 0.01 0M12 8a4 4 0 1 0 0.01 0M3 12h5M16 12h5", // round lens
    "gimbal" to "M9 3h9v6h-9zM13.5 9v3h-5v9M6.5 13v8h4v-8zM13.5 4.7a1.3 1.3 0 1 0 0.01 0", // stabiliser
    "gym" to "M7.5 12h9M7.5 7v10M16.5 7v10M4.5 9v6M19.5 9v6", // dumbbell
    "powermeter" to "M13 2.5l-8 11h6l-1 8 8.5 -11.5h-6z", // bolt
    "bikeparts" to "M12 6a6 6 0 1 0 0.01 0M12 10a2 2 0 1 0 0.01 0M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.2 2.2M16.2 16.2l2.2 2.2M18.4 5.6l-2.2 2.2M7.8 16.2l-2.2 2.2", // gear
    "wahoo" to "M5.5 12a4 4 0 1 0 0.01 0M18.5 12a4 4 0 1 0 0.01 0M5.5 16l3.5 -7h6l3.5 7M9 9l3 7 3 -7M5.5 16h6.5M7.5 7h3M9 9l-0.5 -2M15 9l-0.7 -3h2.5", // bicycle
    "scooter" to "M5 16a2 2 0 1 0 0.01 0M19 16a2 2 0 1 0 0.01 0M7 18h7c0 -2.2 1.5 -4 4 -4l-2.5 -10.5h-3.5", // scooter
    "tesla" to "M5 19h-2v-3.5l3 -1.5 2 -2.5h8l2.5 2.5 2.5 1.5v3.5h-2M9 19h6M7 17a2 2 0 1 0 0.01 0M17 17a2 2 0 1 0 0.01 0M13 1.5l-3 3.7h4l-3 3.8", // electric car
    "vw" to "M5 17h-2v-4l3 -1.5 2.5 -4.5h7l3 4.5 2.5 1.5v4h-2M9 17h6M6 11.5h12.5M7 15a2 2 0 1 0 0.01 0M17 15a2 2 0 1 0 0.01 0", // car
    "porsche" to "M5 17h-2.5v-3l4 -1.5 4 -3.5h4.5l4 4 2.5 1v3h-2.5M9 17h6M6.5 12.5h12.5M7 15a2 2 0 1 0 0.01 0M17 15a2 2 0 1 0 0.01 0", // sports car
    "harley" to "M5 13a3.5 3.5 0 1 0 0.01 0M19 13a3.5 3.5 0 1 0 0.01 0M5 16.5l3.5 -5h7l3.5 5M15.5 11.5l-2 -5h-3M8.5 11.5h-5M8.5 11.5l2 5h3.5l1.5 -5", // motorcycle
    "carwifi" to "M5 19h-2v-3.5l3 -1.5 2 -2.5h8l2.5 2.5 2.5 1.5v3.5h-2M9 19h6M7 17a2 2 0 1 0 0.01 0M17 17a2 2 0 1 0 0.01 0M8.7 8a4.7 4.7 0 0 1 6.6 0M6 5a8.5 8.5 0 0 1 12 0", // car with waves
    "easee" to "M5 21v-16a2 2 0 0 1 2 -2h5a2 2 0 0 1 2 2v16M3.5 21h12M10 7l-2 4h3l-2 4M14 12h2.5v5a1.7 1.7 0 0 0 3.5 0v-8l-2.5 -2.5", // charging point
    "truma" to "M7.5 17h-5v-9a3 3 0 0 1 3 -3h11a4 4 0 0 1 4 4v8M11.5 17h11M5.5 8.5h5v3.5h-5zM14 17v-8h3.5v8M9.5 15a2 2 0 1 0 0.01 0", // caravan
    "victron" to "M3 7h16v10h-16zM19 10h2v4h-2M6 12h4M8 10v4M13 12h3", // battery
    "drone" to "M5.5 2.8a2.7 2.7 0 1 0 0.01 0M18.5 2.8a2.7 2.7 0 1 0 0.01 0M5.5 15.8a2.7 2.7 0 1 0 0.01 0M18.5 15.8a2.7 2.7 0 1 0 0.01 0M9.5 9.5h5v5h-5zM7.5 7.5l2 2M16.5 7.5l-2 2M7.5 16.5l2 -2M16.5 16.5l-2 -2", // drone
    "aircraft" to "M12 2.5c1 0 1.5 1.5 1.5 3v4l8 5v2l-8 -2.5v4l2.5 2v1.5l-4 -1 -4 1v-1.5l2.5 -2v-4l-8 2.5v-2l8 -5v-4c0 -1.5 0.5 -3 1.5 -3z", // aircraft
    "salto" to "M3 6h18v12h-18zM3 10h18M6 14.5h4", // card
    "assa" to "M6 21v-18h12v18M3.5 21h17M14.5 12v1.5", // door
    "dormakaba" to "M5 21v-18h14v18M2.5 21h19M9 7h1M14 7h1M9 11h1M14 11h1M10 21v-5h4v5", // building
    "zebra" to "M3.5 5v14M6.5 5v14M8 5v14M11 5v14M14 5v14M15.5 5v14M17 5v14M20.5 5v14", // barcode
    "beaconnet" to "M12 10a2 2 0 1 0 0.01 0M8 8a5.6 5.6 0 0 0 0 8M16 8a5.6 5.6 0 0 1 0 8M5 5a10 10 0 0 0 0 14M19 5a10 10 0 0 1 0 14", // beacon
    "hygiene" to "M12 3c3.5 4.5 6 7.5 6 11a6 6 0 0 1 -12 0c0 -3.5 2.5 -6.5 6 -11z", // drop
    "wilo" to "M12 5a7 7 0 1 0 0.01 0M8.5 6l10.3 6 -10.3 6M2 12h3M19 12h3", // pump
    "grundfos" to "M12 5a7 7 0 1 0 0.01 0M8.5 6l10.3 6 -10.3 6M2 12h3M19 12h3", // pump
    "hilti" to "M3 5h12v6h-12zM15 6.5h3v3h-3M18 8h4M6.5 11l-1.5 9.5h5l1 -9.5", // drill
    "milwaukee" to "M20 7l-3.3 3 -2.7 -2.7 3 -3.3a5 5 0 0 0 -6.5 6.5l-7 7 2.9 2.9 7 -7a5 5 0 0 0 6.6 -6.4z", // spanner
    "testo" to "M4.5 18a8.7 8.7 0 1 1 15 0zM12 14l3.5 -4.5", // gauge
    "flir" to "M12 2.5c1 4 5.5 6 5.5 11.5a5.5 5.5 0 0 1 -11 0c0 -2.5 1.5 -4 2.5 -5c0.3 2 1 2.8 2 3c0 -3 -0.5 -6.5 1 -9.5z", // flame
    "mahr" to "M2.5 5h19v4h-19zM5 9v10l3.5 -10M14.5 9v10l-3.5 -10M15 5v2M18 5v2M12 5v2", // caliper
    "vega" to "M5 5.5c0 -3.5 14 -3.5 14 0v13c0 3.5 -14 3.5 -14 0zM5 12c2.5 2 4.5 -1.5 7 0s4.5 1.5 7 0", // tank
    "forklift" to "M8 18h3.5M4 18h-1.5v-6h4v-7h4.5l2.5 8v3M17 3v16h5M6 16a2 2 0 1 0 0.01 0M13.5 16a2 2 0 1 0 0.01 0", // forklift
    "tractor" to "M7.5 11.5a4.5 4.5 0 1 0 0.01 0M18.5 15.5a2.5 2.5 0 1 0 0.01 0M5 11.5v-7.5h7l1.5 6h7v5.5M12 17h4M17 10v-4", // tractor
    "traffic" to "M8 2.5h8v19h-8zM12 4.9a1.6 1.6 0 1 0 0.01 0M12 10.4a1.6 1.6 0 1 0 0.01 0M12 15.9a1.6 1.6 0 1 0 0.01 0", // traffic light
    "wifi7" to "M3 9.5a13 13 0 0 1 18 0M6 13a8.5 8.5 0 0 1 12 0M9 16.3a4.3 4.3 0 0 1 6 0M12 19.5h0.01", // waves
    "owe" to "M12 3l7.5 3v5c0 5 -3 8 -7.5 10c-4.5 -2 -7.5 -5 -7.5 -10v-5zM8.5 12l2.5 2.5 4.5 -5", // shield
    "wep" to "M5.5 11h13v9.5h-13zM8.5 11v-4.5a3.5 3.5 0 0 1 6.8 -1.2M12 14.5v2.5", // open lock
    "oldwifi" to "M3 14h18v6h-18zM7 14v-9M17 14v-9M6.5 17h0.01M10 17h0.01", // old router
    "epson" to "M6 9v-6h9l3 3v3M3 9h18v8h-3M6 17h-3v-8M6 14h12v7h-12zM9 17.5h6", // printer
    "canon" to "M3 7h4l2 -3h6l2 3h4v12h-18zM12 9a4 4 0 1 0 0.01 0M18 9.5h0.01", // camera or printer
    "photocamera" to "M4 8h3v-2h4v2h9v11h-16zM13.5 10a3.5 3.5 0 1 0 0.01 0M6.5 11h2", // camera for photographers
    "galaxywear" to "M8 7h8v10h-8zM9.5 7l0.5 -4.5h4l0.5 4.5M9.5 17l0.5 4.5h4l0.5 -4.5M10.5 10.5h3M10.5 13.5h2", // watch or earbuds
    "nokiabox" to "M7 8h10v13h-10zM10 18h4M9 5a4.5 4.5 0 0 1 6 0M6.8 2.8a8 8 0 0 1 10.4 0", // internet box
    "govee" to "M4 6h13a3 3 0 0 1 0 6h-10a3 3 0 0 0 0 6h13M7 6v-2M12 6v-2M9 12v-2M14 12v-2M10 18v-2M15 18v-2", // light or sensor
    "switchbot" to "M5 8h14v11h-14zM12 8v-3.5M12 3h0.01M9 12v1.5M15 12v1.5M9.5 16.5h5M3 12v3M21 12v3", // small home robot
    "nespresso" to "M5 3h13v5h-7v9h8v4h-14zM12.5 11h5v2.5a2.5 2.5 0 0 1 -5 0z", // coffee machine
    "somfy" to "M3 3h18v3h-18zM5 6v11h14v-11M5 9.5h14M5 13h14M12 17v3.5", // blinds or camera
    "velux" to "M6.5 4h11l3.5 16h-18zM12 4v16M5 12h14", // roof window
    "geberit" to "M6 3h5v8h-5zM6 11h14a7 6 0 0 1 -7 6h-3zM10 17l-1 4h7l-1 -4.5", // toilet or tap
    "nest" to "M6.5 3.5h11l3 3v11l-3 3h-11l-3 -3v-11zM12 8.5a3.5 3.5 0 1 0 0.01 0", // alarm, speaker…
    "echo" to "M12 3.5a8.5 8 0 1 0 0.01 0M4.5 15.5h15M9 9.5h0.01M12 8.5h0.01M15 9.5h0.01", // Echo speaker
    "dlinkcam" to "M12 3a6.5 6.5 0 1 0 0.01 0M12 7a2.5 2.5 0 1 0 0.01 0M9 15.5l-2 5h10l-2 -5", // camera that watches
    "sony" to "M4.5 15v-4a7.5 7.5 0 0 1 15 0v4M4.5 13a2.5 3.5 0 0 1 0 7zM19.5 13a2.5 3.5 0 0 0 0 7zM12 9v5M9.7 10.5v2M14.3 10.5v2", // headphones or speaker
    "sennheiser" to "M4 14v-2a8 8 0 0 1 16 0v2M6 12.5a3 4 0 1 0 0.01 0M18 12.5a3 4 0 1 0 0.01 0", // headphones
    "nothing" to "M9 4a4 4 0 0 0 -4 4c0 2 1.5 3 3 3v7h3v-11a3 3 0 0 0 -2 -3zM8 8h0.01M17 6h0.01M17 10h0.01M17 14h0.01M17 18h0.01M14 20h0.01M20 20h0.01", // earbuds
    "jabra" to "M5 14v-2.5a7 7 0 0 1 14 0v2.5M5 13h3v5.5h-3zM16 13h3v5.5h-3zM17.5 18.5c0 2 -2 2.5 -4.5 2.5", // headset
    "pokemon" to "M12 3a9 9 0 1 0 0.01 0M3 12h6M15 12h6M12 9a3 3 0 1 0 0.01 0", // GO Plus
    "fitbit" to "M9 6.5h6v11h-6zM10 6.5v-4h4v4M10 17.5v4h4v-4M10.8 12h0.7l0.7 -1.8 0.9 3.2 0.5 -1.4", // band or watch
    "huaweiwear" to "M12 6a6 6 0 1 0 0.01 0M9 6.8l0.7 -4.3h4.6l0.7 4.3M9 17.2l0.7 4.3h4.6l0.7 -4.3M9.5 13.5l1.5 -2 1.5 1 2 -2.5", // watch or band
    "amazfit" to "M7.5 6.5h9v11h-9zM9 6.5l0.5 -4h5l0.5 4M9 17.5l0.5 4h5l0.5 -4M12.8 9l-2 3.2h2.6l-2 3", // watch or band
    "lime" to "M4 17a2 2 0 1 0 0.01 0M17 17a2 2 0 1 0 0.01 0M6 19h9l-1.5 -15h-3M17 3.5a3 3 0 0 1 4.5 3a3 3 0 0 1 -4.5 -3z", // scooter or bike to rent
    "smartcar" to "M4 17h-1.5v-4.5l3 -1 2 -5h8l3.5 5 2.5 1v4.5h-1.5M8.5 17h7M12 6.5v5M5.5 11.5h13.5M6.3 15a2 2 0 1 0 0.01 0M17.7 15a2 2 0 1 0 0.01 0", // electric car
    "ebike" to "M5.5 13a4 4 0 1 0 0.01 0M18.5 13a4 4 0 1 0 0.01 0M5.5 17l3.5 -6h6l3.5 6M8 8.5h3M15 11l-0.8 -3h2.3M12.5 2l-2.3 3.2h3l-2.3 3.2", // electric bicycle
    "trackunit" to "M2.5 15h10v4h-10zM4.5 15v-5h5l2 5M9.5 11l5 -6 5 4v5M19.5 14l-3 1 1.5 3 3.5 -2zM2.5 21h10", // tracker of a machine
    "sumup" to "M6 3h12v18h-12zM8.5 5.5h7v4h-7zM9 13h0.01M12 13h0.01M15 13h0.01M9 16h0.01M12 16h0.01M15 16h0.01", // card reader
    "sunmi" to "M6 3h12v16l-2 -1.5 -2 1.5 -2 -1.5 -2 1.5 -2 -1.5 -2 1.5zM9 7h6M9 10.5h6M9 14h3", // till printer
    "hager" to "M4 3h16v18h-16zM7 7h3v5h-3zM14 7h3v5h-3zM7 16h10M8.5 8.5v1M15.5 9.5v1", // building control
    "niko" to "M3 4h18M8 4a4 4 0 0 0 8 0M12 11v3M8.5 10.5l-1.8 2.5M15.5 10.5l1.8 2.5M5 20c2 -3 4 -3 7 -1s5 2 7 -1", // motion sensor
    "carel" to "M12 2.5v19M3.8 7.2l16.4 9.6M20.2 7.2l-16.4 9.6M9.5 4l2.5 2.5 2.5 -2.5M9.5 20l2.5 -2.5 2.5 2.5", // cooling control
    "daikin" to "M3 5h18v7h-18zM6 9h12M7 15c0 2 -1.5 2 -1.5 4M12 15c0 2 -1.5 2 -1.5 4M17 15c0 2 -1.5 2 -1.5 4", // air conditioner
    "talento" to "M12 3.5a8.5 8.5 0 1 0 0.01 0M12 7v5l3.5 2M4 21h4M16 21h4", // time switch
    "yealink" to "M4 5h16v11h-16zM7.5 10.5l2.5 2.5 5 -5M9 20h6", // meeting room panel
)

/** Empty if it has none. */
fun pictureOf(one: Species) = PICTURES[one.id].orEmpty()

/** What is on each medal, by its name, drawn in the same way. */
private val MEDALS: Map<String, String> = mapOf(
    "first rare" to "M6 4h12l4 5 -10 12 -10 -12zM2 9h20M9 9l3 12 3 -12M9 9l3 -5 3 5", // gem
    "first very rare" to "M3 18v-11l5 5 4 -8 4 8 5 -5v11zM3 21h18", // crown
    "first legendary" to "M12 2.5l2.9 6.2 6.6 0.9 -4.8 4.7 1.2 6.7 -5.9 -3.3 -5.9 3.3 1.2 -6.7 -4.8 -4.7 6.6 -0.9z", // star
    "25 types" to "M4 4h7v7h-7zM13 4h7v7h-7zM4 13h7v7h-7zM13 13h7v7h-7z", // tiles
    "50 types" to "M4 5h5v15h-5zM9 5h5v15h-5zM14.5 6l4.3 -1.2 3.2 14 -4.3 1.2zM4 9h10", // shelf of books
    "75 types" to "M3 20h18M5 20v-9M9.7 20v-9M14.3 20v-9M19 20v-9M3 11h18l-9 -7z", // museum
    "100 types" to "M7 3h10v7a5 5 0 0 1 -10 0zM7 5h-3.5c0 4 1.5 6 4 6M17 5h3.5c0 4 -1.5 6 -4 6M12 15v3M8 21h8v-3h-8z", // cup
    "a whole set" to "M4 8h4.5c-1.5 -5 6 -5 4.5 0h5v4.5c5 -1.5 5 6 0 4.5v4h-14z", // piece of a puzzle
    "rich walk" to "M5 9h14l-1.5 12h-11zM8.5 9v-2a3.5 3.5 0 0 1 7 0v2M12 12v6M9 15h6", // full basket
    "on the list" to "M12 3a9 9 0 1 0 0.01 0M12 7.5a4.5 4.5 0 1 0 0.01 0M12 12h0.01M12 1v4M12 19v4M1 12h4M19 12h4", // target
    "by itself" to "M5 9h14v10h-14zM12 9v-4M12 4h0.01M9 13h0.01M15 13h0.01M9.5 16h5M2.5 12v4M21.5 12v4", // robot
    "night shift" to "M14 3a9 9 0 1 0 7 13a8 8 0 0 1 -7 -13zM18.5 4v4M16.5 6h4", // moon
    "5 km" to "M6 5c2.5 0 3 3 2.5 6h-4.5c-0.5 -3 0 -6 2 -6zM4.5 13.5h3.5c0 3 -3.5 3 -3.5 0zM17 3c-2.5 0 -3 3 -2.5 6h4.5c0.5 -3 0 -6 -2 -6zM15.5 11.5h3.5c0 3 -3.5 3 -3.5 0z", // footprints
    "25 km" to "M3 4h6v10l8 2.5a4 4 0 0 1 4 3.5h-18zM9 8h-2.5M9 11h-2.5M3 17h10", // boot
    "100 km" to "M2 20l7 -12 4 6 2.5 -3.5 6.5 9.5zM9 8v-5l5 2 -5 2", // mountain with a flag
    "in the crowd" to "M12 5a3 3 0 1 0 0.01 0M5 7a2.3 2.3 0 1 0 0.01 0M19 7a2.3 2.3 0 1 0 0.01 0M7 20v-3.5a5 5 0 0 1 10 0v3.5M1.5 19v-2.5a3.5 3.5 0 0 1 5 -3M22.5 19v-2.5a3.5 3.5 0 0 0 -5 -3", // people
    "far from everybody" to "M12 21v-9M12 12c-4 -5 -7 -3 -8 0c3 -1 5 -1 8 0c-1 -6 3 -7 6 -6c-2 1.5 -4 3 -6 6c4 -2 7 0 7.5 4c-2 -2.5 -4.5 -3.5 -7.5 -4M4 21h16", // palm on an island
    "living fossil" to "M12 12a1.5 1.5 0 1 1 1.5 1.5a4 4 0 1 1 1.5 -5.5a6.5 6.5 0 1 1 -9.5 7.5a8.5 8.5 0 1 1 15.5 1.5", // ammonite
)

/** Empty if it has none. */
fun pictureOf(medal: Medal) = MEDALS[medal.name].orEmpty()

private const val WAVES = "M12 12h0.01M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.5 5.5a9.2 9.2 0 0 0 0 13M18.5 5.5a9.2 9.2 0 0 1 0 13"
const val WIFI_PICTURE = "M12 18.5h0.01M8.5 15a5 5 0 0 1 7 0M5.5 11.5a9.3 9.3 0 0 1 13 0M2.5 8a13.5 13.5 0 0 1 19 0"
const val EYE_PICTURE = "M2 12c2.5 -4.5 6 -7 10 -7s7.500 2.500 10 7c-2.500 4.500 -6 7 -10 7s-7.500 -2.500 -10 -7zM12 9a3 3 0 1 0 0.01 0"
const val WALK_PICTURE = "M13 2.500a1.800 1.800 0 1 0 0.01 0M12.500 8l-1.500 6 3.500 3 1 4.500M11 14l-1.500 4 -3 3.500M12.500 8l-4 2 -1 3.500M12.500 8l2 3 3.500 1.500"
const val PLAY_PICTURE = "M7 4l12 8l-12 8z"
const val REPORT_PICTURE = "M12 3l2.700 5.800 6.300 0.800 -4.600 4.400 1.200 6.300 -5.600 -3.100 -5.600 3.100 1.200 -6.300 -4.600 -4.400 6.300 -0.800z"
const val CLOCK_PICTURE = "M12 3a9 9 0 1 0 0.01 0M12 7v5l3.500 2"

/** A line drawing of each [Kind]. */
fun pictureOf(kind: Kind): String = when (kind) {
    Kind.LOST -> PICTURES.getValue("findhub")
    Kind.DRONE -> "M9.500 9.500h5v5h-5zM9.500 9.500l-3.500 -3.500M14.500 9.500l3.500 -3.500M9.500 14.500l-3.500 3.500M14.500 14.500l3.500 3.500M2.500 6h7M14.500 6h7M2.500 18h7M14.500 18h7"
    Kind.FINDABLE -> PICTURES.getValue("airtag")
    Kind.APPLE -> PICTURES.getValue("apple")
    Kind.PHONE -> PICTURES.getValue("apple")
    Kind.COMPUTER -> PICTURES.getValue("windows")
    Kind.SCREEN -> PICTURES.getValue("samsung")
    Kind.AUDIO -> PICTURES.getValue("bose")
    Kind.WEARABLE -> PICTURES.getValue("garmin")
    Kind.HOME -> PICTURES.getValue("tuya")
    Kind.BEACON -> WAVES
    Kind.INPUT -> PICTURES.getValue("logitech")
    Kind.MACHINE -> "M2 6h12v10h-12zM14 10h4l3.500 3.500v2.500h-7.500M6 16a2 2 0 1 0 0.01 0M17.500 16a2 2 0 1 0 0.01 0"
    Kind.MAKER -> PICTURES.getValue("xiaomi")
    Kind.SILENT -> "M8.500 9a3.500 3.500 0 1 1 5.300 3c-1.200 0.700 -1.800 1.400 -1.800 2.800M12 18.500h0.01"
}
