package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.graphics.Color

private const val CHANNEL_MAX = 255
private const val COLOR_CHANNELS = 3
private const val PERCENT = 100f
private const val FULL_TURN = 360f
private const val SHORT_HEX_MAX = 4
private const val HEX_RADIX = 16
private const val HEX_PAIR = 2

internal const val CSS_NUMBER = """[+-]?(?:\d+(?:\.\d+)?|\.\d+)(?:e[+-]?\d+)?"""
private val Quantity = Regex("""($CSS_NUMBER)(%|deg|grad|rad|turn|)""")
private val Hex = Regex("""#([0-9a-f]{3,4}|[0-9a-f]{6}|[0-9a-f]{8})""")
private val Function = Regex("""(rgba?|hsla?|color-mix)\(\s*(.*?)\s*\)""", RegexOption.DOT_MATCHES_ALL)
private val Spaces = Regex("""\s+""")
private val DegreesPerUnit = mapOf("" to 1f, "deg" to 1f, "grad" to 0.9f, "rad" to 57.29578f, "turn" to FULL_TURN)

private val NamedColors: Map<String, CssColor> = """
  aliceblue f0f8ff antiquewhite faebd7 aqua 00ffff aquamarine 7fffd4 azure f0ffff beige f5f5dc bisque ffe4c4
  black 000000 blanchedalmond ffebcd blue 0000ff blueviolet 8a2be2 brown a52a2a burlywood deb887 cadetblue 5f9ea0
  chartreuse 7fff00 chocolate d2691e coral ff7f50 cornflowerblue 6495ed cornsilk fff8dc crimson dc143c cyan 00ffff
  darkblue 00008b darkcyan 008b8b darkgoldenrod b8860b darkgray a9a9a9 darkgreen 006400 darkgrey a9a9a9
  darkkhaki bdb76b darkmagenta 8b008b darkolivegreen 556b2f darkorange ff8c00 darkorchid 9932cc darkred 8b0000
  darksalmon e9967a darkseagreen 8fbc8f darkslateblue 483d8b darkslategray 2f4f4f darkslategrey 2f4f4f
  darkturquoise 00ced1 darkviolet 9400d3 deeppink ff1493 deepskyblue 00bfff dimgray 696969 dimgrey 696969
  dodgerblue 1e90ff firebrick b22222 floralwhite fffaf0 forestgreen 228b22 fuchsia ff00ff gainsboro dcdcdc
  ghostwhite f8f8ff gold ffd700 goldenrod daa520 gray 808080 green 008000 greenyellow adff2f grey 808080
  honeydew f0fff0 hotpink ff69b4 indianred cd5c5c indigo 4b0082 ivory fffff0 khaki f0e68c lavender e6e6fa
  lavenderblush fff0f5 lawngreen 7cfc00 lemonchiffon fffacd lightblue add8e6 lightcoral f08080 lightcyan e0ffff
  lightgoldenrodyellow fafad2 lightgray d3d3d3 lightgreen 90ee90 lightgrey d3d3d3 lightpink ffb6c1
  lightsalmon ffa07a lightseagreen 20b2aa lightskyblue 87cefa lightslategray 778899 lightslategrey 778899
  lightsteelblue b0c4de lightyellow ffffe0 lime 00ff00 limegreen 32cd32 linen faf0e6 magenta ff00ff maroon 800000
  mediumaquamarine 66cdaa mediumblue 0000cd mediumorchid ba55d3 mediumpurple 9370db mediumseagreen 3cb371
  mediumslateblue 7b68ee mediumspringgreen 00fa9a mediumturquoise 48d1cc mediumvioletred c71585
  midnightblue 191970 mintcream f5fffa mistyrose ffe4e1 moccasin ffe4b5 navajowhite ffdead navy 000080
  oldlace fdf5e6 olive 808000 olivedrab 6b8e23 orange ffa500 orangered ff4500 orchid da70d6 palegoldenrod eee8aa
  palegreen 98fb98 paleturquoise afeeee palevioletred db7093 papayawhip ffefd5 peachpuff ffdab9 peru cd853f
  pink ffc0cb plum dda0dd powderblue b0e0e6 purple 800080 rebeccapurple 663399 red ff0000 rosybrown bc8f8f
  royalblue 4169e1 saddlebrown 8b4513 salmon fa8072 sandybrown f4a460 seagreen 2e8b57 seashell fff5ee
  sienna a0522d silver c0c0c0 skyblue 87ceeb slateblue 6a5acd slategray 708090 slategrey 708090 snow fffafa
  springgreen 00ff7f steelblue 4682b4 tan d2b48c teal 008080 thistle d8bfd8 tomato ff6347 turquoise 40e0d0
  violet ee82ee wheat f5deb3 white ffffff whitesmoke f5f5f5 yellow ffff00 yellowgreen 9acd32 transparent 00000000
""".trim().split(Spaces).chunked(2).associate { (name, digits) -> name to hexColor(digits) }

sealed interface CssColor {
  fun resolve(current: Color): Color = when (this) {
    is Fixed -> color
    Current -> current
    is Mixed -> mix(first.resolve(current), second.resolve(current), firstShare, secondShare)
  }

  data class Fixed(val color: Color) : CssColor

  data object Current : CssColor

  data class Mixed(val first: CssColor, val second: CssColor, val firstShare: Float, val secondShare: Float) : CssColor
}

fun parseCssColor(value: String): CssColor? {
  val text = value.trim().lowercase()
  return NamedColors[text]
    ?: CssColor.Current.takeIf { text == "currentcolor" }
    ?: Hex.matchEntire(text)?.let { hexColor(it.groupValues[1]) }
    ?: Function.matchEntire(text)?.destructured?.let { (name, arguments) -> functionColor(name, arguments) }
}

private fun hexColor(digits: String): CssColor {
  val pairs = if (digits.length <= SHORT_HEX_MAX) digits.map { "$it$it" } else digits.chunked(HEX_PAIR)
  val channels = pairs.map { it.toInt(HEX_RADIX) } + CHANNEL_MAX
  val (red, green, blue, alpha) = channels
  return CssColor.Fixed(Color(red, green, blue, alpha))
}

private fun functionColor(name: String, arguments: String): CssColor? = when (name) {
  "color-mix" -> parseColorMix(arguments)
  else -> channelColor(isRgb = name.startsWith("rgb"), arguments)?.let(CssColor::Fixed)
}

private fun channelColor(isRgb: Boolean, arguments: String): Color? {
  val parts = if (',' in arguments) commaChannels(isRgb, arguments) else spaceChannels(arguments)
  val (first, second, third, opacity) = parts ?: return null
  val alpha = share(opacity, whole = 1f)
  return if (isRgb) {
    listOf(first, second, third).map { share(it, CHANNEL_MAX.toFloat()) }.plus(alpha).allRead()
      ?.let { (red, green, blue, opaque) -> Color(red, green, blue, opaque) }
  } else {
    listOf(hue(first), share(second, PERCENT), share(third, PERCENT), alpha).allRead()
      ?.let { (hue, saturation, lightness, opaque) -> Color.hsl(hue, saturation, lightness, opaque) }
  }
}

private fun List<Float?>.allRead(): List<Float>? = filterNotNull().takeIf { it.size == size }

private fun commaChannels(isRgb: Boolean, arguments: String): List<String>? {
  val parts = arguments.split(',').map(String::trim)
  val percents = parts.take(COLOR_CHANNELS).map { it.endsWith('%') }
  val unitsFit = if (isRgb) percents.distinct().size == 1 else percents.drop(1).all { it }
  return parts.takeIf { unitsFit && "none" !in it }?.withOpacity()
}

private fun spaceChannels(arguments: String): List<String>? {
  val sides = arguments.split('/').map(String::trim)
  val channels = sides.first().split(Spaces)
  return if (channels.size == COLOR_CHANNELS) (channels + sides.drop(1)).withOpacity() else null
}

private fun List<String>.withOpacity(): List<String>? = when (size) {
  COLOR_CHANNELS -> this + "1"
  COLOR_CHANNELS + 1 -> this
  else -> null
}

private fun share(text: String, whole: Float): Float? {
  val (amount, unit) = Quantity.matchEntire(if (text == "none") "0" else text)?.destructured ?: return null
  return when (unit) {
    "" -> amount.toFloat() / whole
    "%" -> amount.toFloat() / PERCENT
    else -> null
  }?.coerceIn(0f, 1f)
}

private fun hue(text: String): Float? {
  val (amount, unit) = Quantity.matchEntire(if (text == "none") "0" else text)?.destructured ?: return null
  return DegreesPerUnit[unit]?.let { (amount.toFloat() * it).mod(FULL_TURN) }?.takeIf(Float::isFinite)
}
