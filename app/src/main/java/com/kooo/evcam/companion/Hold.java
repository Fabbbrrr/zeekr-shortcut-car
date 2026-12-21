package com.kooo.evcam.companion;

/** Something that repeats while a finger is down and must be stopped when the page or the screen leaves (Widgets keeps a list). */
interface Hold {
    void done(boolean show);
}
