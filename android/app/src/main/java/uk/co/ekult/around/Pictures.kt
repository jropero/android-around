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
)

/** Empty if it has none. */
fun pictureOf(one: Species) = PICTURES[one.id].orEmpty()
