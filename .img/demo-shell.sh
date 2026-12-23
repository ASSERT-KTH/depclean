# Shell helpers for the demo recordings, sourced by the hidden setup of .img/*.tape.
# Colours are from the Catppuccin Mocha palette, the icons need a Nerd Font.

_rgb() { printf '\e[38;2;%sm' "$1"; }
_MAUVE='203;166;247' _BLUE='137;180;250' _GREEN='166;227;161' _SUBTEXT='166;173;200' _BASE='30;30;46'

# A Java icon, the directory and a chevron; .img/demo-style.tape waits for the chevron
PS1="\[$(_rgb $_GREEN)\]"$'\ue738'" \[$(_rgb $_BLUE)\]\W \[$(_rgb $_MAUVE)\]❯\[\e[0m\] "

# intro <title> <subtitle>: the title card shown before the first step
intro() {
  printf '\n\n  \e[1m%s%s  %s\e[0m\n\n  %s%s\e[0m\n' \
    "$(_rgb $_MAUVE)" $'\uf487' "$1" "$(_rgb $_SUBTEXT)" "$2"
}

# caption <step> <title> <text>: a badge with the step, its title and a short explanation
caption() {
  printf '\e[1;48;2;%sm\e[38;2;%sm %s \e[0m \e[1m%s%s\e[0m\n%s%s\e[0m\n\n' \
    "$_MAUVE" "$_BASE" "$1" "$(_rgb $_MAUVE)" "$2" "$(_rgb $_SUBTEXT)" "$3"
}
