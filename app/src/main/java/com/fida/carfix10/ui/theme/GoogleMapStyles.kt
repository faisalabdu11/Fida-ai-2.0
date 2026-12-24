package com.fida.carfix10.ui.theme

/**
 * Dark automotive Google Maps style JSON (public styling configuration).
 * Keeps real Google Maps roads, labels, water, and landmarks legible inside a dark RGB dashboard.
 */
object GoogleMapStyles {
    const val DARK_AUTOMOTIVE_JSON = """
[
  {"elementType":"geometry","stylers":[{"color":"#0b1224"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#8ca6d6"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#070b16"}]},
  {"featureType":"administrative.locality","elementType":"labels.text.fill","stylers":[{"color":"#c9dcff"}]},
  {"featureType":"poi","elementType":"labels.text.fill","stylers":[{"color":"#6f8bb8"}]},
  {"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#0d2029"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"#1b2a4a"}]},
  {"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#27406b"}]},
  {"featureType":"road","elementType":"labels.text.fill","stylers":[{"color":"#a7c0ec"}]},
  {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#243d6e"}]},
  {"featureType":"road.highway","elementType":"geometry.stroke","stylers":[{"color":"#3a6db8"}]},
  {"featureType":"road.highway","elementType":"labels.text.fill","stylers":[{"color":"#e2eeff"}]},
  {"featureType":"transit","elementType":"geometry","stylers":[{"color":"#15223c"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#071a33"}]},
  {"featureType":"water","elementType":"labels.text.fill","stylers":[{"color":"#4c79b5"}]}
]
"""
}
