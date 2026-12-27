#define SDL_MAIN_HANDLED
#include <vulkan/vulkan_core.h>
#include <vulkan/vulkan_android.h>
#include <SDL3/SDL.h>
#include <SDL3/SDL_vulkan.h>
#include <android/native_window.h>
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include "environ/environ.h"
extern struct pojav_environ_s *pojav_environ;
int main(void) {
    struct pojav_environ_s state={0};
    ANativeWindow surface={1920,1080};
    state.pojavWindow=&surface;
    state.savedWidth=1920; state.savedHeight=1080;
    pojav_environ=&state;
    assert(SDL_Init(SDL_INIT_VIDEO|SDL_INIT_EVENTS));
    assert(state.sdlBridgeActive && state.isInputReady && state.isUseStackQueueCall);
    SDL_Window *w=SDL_CreateWindow("Game",1920,1080,SDL_WINDOW_VULKAN|SDL_WINDOW_RESIZABLE);
    assert(w && SDL_GetWindowID(w)==1);
    int width=0,height=0;
    assert(SDL_GetWindowSizeInPixels(w,&width,&height) && width==1920 && height==1080);
    SDL_Window *u=SDL_CreateWindow("Utility",1,1,SDL_WINDOW_VULKAN|SDL_WINDOW_HIDDEN|SDL_WINDOW_UTILITY);
    assert(u && u!=w && SDL_GetWindowID(u)==2 && SDL_GetWindowFromID(2)==u);
    assert(SDL_GetWindowSizeInPixels(u,&width,&height) && width==1 && height==1);
    SDL_DestroyWindow(u);
    assert(SDL_GetWindowFromID(2)==NULL);
    assert(SDL_SetWindowFullscreen(w,true) && (SDL_GetWindowFlags(w)&SDL_WINDOW_FULLSCREEN));
    assert(SDL_SetWindowFullscreen(w,false) && !(SDL_GetWindowFlags(w)&SDL_WINDOW_FULLSCREEN));
    SDL_Event e;
    while(SDL_PollEvent(&e)){}
    state.events[0]=(GLFWInputEvent){1005,65,0,1,0}; // A pressed
    state.events[1]=(GLFWInputEvent){1006,1,1,0,0}; // right mouse pressed
    state.events[2]=(GLFWInputEvent){1009,0x00020001,0,0,0}; // Android loses focus
    state.events[3]=(GLFWInputEvent){1008,1280,720,0,0}; // resize
    state.events[4]=(GLFWInputEvent){1000,97,0,0,0}; // ASCII text
    state.inEventIndex=5;
    atomic_store(&state.eventCounter,5);
    int key=0,mouse=0,focus=0,resize=0,text=0;
    while(SDL_PollEvent(&e)){
       if(e.type==SDL_EVENT_KEY_DOWN){assert(e.key.scancode==SDL_SCANCODE_A);key++;}
       if(e.type==SDL_EVENT_MOUSE_BUTTON_DOWN){assert(e.button.button==SDL_BUTTON_RIGHT);mouse++;}
       if(e.type==SDL_EVENT_WINDOW_FOCUS_LOST)focus++;
       if(e.type==SDL_EVENT_WINDOW_RESIZED){assert(e.window.data1==1280 && e.window.data2==720);resize++;}
       if(e.type==SDL_EVENT_TEXT_INPUT){assert(e.text.text[0]=='a');text++;}
    }
    assert(key==1 && mouse==1 && focus==1 && resize==1 && text==1);
    assert(atomic_load(&state.eventCounter)==0);
    assert(!(SDL_GetWindowFlags(w)&SDL_WINDOW_INPUT_FOCUS));
    Uint32 n=0;
    const char* const* extensions=SDL_Vulkan_GetInstanceExtensions(&n);
    assert(n==2 && extensions);
    // Vulkan library probing must not change the currently selected renderer.
    state.config_renderer=2;
    assert(SDL_Vulkan_LoadLibrary(NULL));
    assert(state.config_renderer==2);
    VkSurfaceKHR vkSurface=0;
    assert(SDL_Vulkan_CreateSurface(w,(VkInstance)(uintptr_t)0x1234,NULL,&vkSurface));
    assert(vkSurface==(VkSurfaceKHR)(uintptr_t)0x5678);
    SDL_Vulkan_DestroySurface((VkInstance)(uintptr_t)0x1234,vkSurface,NULL);
    assert(!SDL_Vulkan_CreateSurface(w,(VkInstance)(uintptr_t)0x2222,NULL,&vkSurface));
    SDL_DestroyWindow(w);
    SDL_Quit();
    puts("PASS: SDL lifecycle, distinct windows, input ring, key/button mapping, focus, resize and Vulkan extension enumeration, capability probe, Android surface ABI and error handling");
}
