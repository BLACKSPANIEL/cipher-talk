// Windows: не показывать консоль в release-сборке.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    cipher_talk_desktop_lib::run()
}
