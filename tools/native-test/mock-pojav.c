#include <vulkan/vulkan_core.h>
#include <vulkan/vulkan_android.h>
#include <android/native_window.h>
#include <dlfcn.h>
#include <stdint.h>
#include <string.h>
int pojavInit(void) {return 1;}
void *maybe_load_vulkan(void) {return dlopen("libpojavexec.so", RTLD_NOW|RTLD_LOCAL);}
static VKAPI_ATTR VkResult VKAPI_CALL mockCreate(VkInstance instance,const VkAndroidSurfaceCreateInfoKHR *info,const VkAllocationCallbacks *allocator,VkSurfaceKHR *surface) {
 (void)allocator;
 if(instance!=(VkInstance)(uintptr_t)0x1234 || !info || info->sType!=VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR || info->flags || info->pNext || !info->window || info->window->width!=1920 || info->window->height!=1080 || !surface) return VK_ERROR_INITIALIZATION_FAILED;
 *surface=(VkSurfaceKHR)(uintptr_t)0x5678; return VK_SUCCESS;
}
static VKAPI_ATTR void VKAPI_CALL mockDestroy(VkInstance instance,VkSurfaceKHR surface,const VkAllocationCallbacks *allocator) {(void)instance;(void)surface;(void)allocator;}
VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vkGetInstanceProcAddr(VkInstance instance,const char *name) {
 (void)instance;
 if(!strcmp(name,"vkCreateAndroidSurfaceKHR"))return (PFN_vkVoidFunction)mockCreate;
 if(!strcmp(name,"vkDestroySurfaceKHR"))return (PFN_vkVoidFunction)mockDestroy;
 return NULL;
}
